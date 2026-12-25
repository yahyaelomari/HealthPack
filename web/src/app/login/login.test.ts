import { exportJWK, generateKeyPair, SignJWT } from 'jose';
import { NextRequest, type NextResponse } from 'next/server';
import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { CookieJar } from '../../../test/cookies';
import { json, type Received, serve, type TestServer } from '../../../test/server';
import { renew } from '@/lib/keycloak';
import { readSession, type Session, writeSession } from '@/lib/session';
import { POST as logOut } from '../logout/route';
import { GET as comeBack } from './callback/route';
import { GET as logIn } from './route';

const APP = 'http://localhost:3030';

let keycloak: TestServer;
/** What the token address answers next */
let answer: (request: Received) => Promise<{ status: number; body: unknown }>;
let idTokenFor: (nonce: string) => Promise<string>;

beforeAll(async () => {
  const { privateKey, publicKey } = await generateKeyPair('RS256');
  const jwk = { ...(await exportJWK(publicKey)), kid: 'k1', alg: 'RS256', use: 'sig' };
  keycloak = await serve(async (request, response) => {
    if (request.url === '/.well-known/openid-configuration') {
      json(response, 200, {
        issuer: keycloak.url,
        authorization_endpoint: `${keycloak.url}/auth`,
        token_endpoint: `${keycloak.url}/token`,
        jwks_uri: `${keycloak.url}/keys`,
        end_session_endpoint: `${keycloak.url}/logout`,
      });
    } else if (request.url === '/keys') {
      json(response, 200, { keys: [jwk] });
    } else {
      const { status, body } = await answer(request);
      json(response, status, body);
    }
  });
  idTokenFor = (nonce) =>
    new SignJWT({ nonce })
      .setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(keycloak.url)
      .setAudience('healthpack-web')
      .setSubject('someone')
      .setIssuedAt()
      .setExpirationTime('5m')
      .sign(privateKey);
});

afterAll(() => keycloak.close());

beforeEach(() => {
  vi.stubEnv('KEYCLOAK_ISSUER_URI', keycloak.url);
  vi.spyOn(console, 'error').mockImplementation(() => {});
  answer = async () => ({ status: 500, body: {} });
});

const whereTo = (response: NextResponse) => new URL(response.headers.get('location') ?? '');

/** Keeps what the answer sets, as a browser does. */
function keep(jar: CookieJar, response: NextResponse) {
  for (const { name, value, maxAge } of response.cookies.getAll()) {
    jar.set(name, value, { maxAge });
  }
}

function request(path: string, jar: CookieJar, method = 'GET') {
  const cookie = [...jar.values].map(([name, value]) => `${name}=${value}`).join('; ');
  return new NextRequest(`http://internal:3030${path}`, { method, headers: { cookie } });
}

async function start(returnTo: string) {
  const jar = new CookieJar();
  const response = await logIn(request(`/login?returnTo=${encodeURIComponent(returnTo)}`, jar));
  keep(jar, response);
  return { jar, asked: whereTo(response).searchParams };
}

async function tokensWith(nonce: string) {
  const body = {
    access_token: 'access-1',
    refresh_token: 'refresh-1',
    id_token: await idTokenFor(nonce),
    token_type: 'Bearer',
    expires_in: 300,
  };
  return async () => ({ status: 200, body });
}

describe('logging in', () => {
  it('goes to Keycloak and comes back to the page that was asked for', async () => {
    const { jar, asked } = await start('/appointments?page=2');
    expect(Object.fromEntries(asked)).toMatchObject({
      client_id: 'healthpack-web',
      response_type: 'code',
      code_challenge_method: 'S256',
      redirect_uri: `${APP}/login/callback`,
    });
    answer = await tokensWith(asked.get('nonce') ?? '');

    const response = await comeBack(request(`/login/callback?code=c1&state=${asked.get('state')}`, jar));

    expect(whereTo(response).href).toBe(`${APP}/appointments?page=2`);
    keep(jar, response);
    expect(await readSession(jar)).toMatchObject({ accessToken: 'access-1', refreshToken: 'refresh-1' });
    expect([...jar.values.keys()]).not.toContain('healthpack-login');
    const sent = new URLSearchParams(keycloak.received.at(-1)?.body);
    expect(sent.get('code')).toBe('c1');
    expect(sent.get('code_verifier')).toMatch(/^[\w-]{43,}$/);
  });

  it('refuses an answer to a login that another browser began', async () => {
    const mine = await start('/');
    const theirs = await start('/');

    const response = await comeBack(request(`/login/callback?code=c1&state=${theirs.asked.get('state')}`, mine.jar));

    expect(whereTo(response).href).toBe(`${APP}/login/problem?why=refused`);
    expect(response.cookies.get('healthpack-session.0')).toBeUndefined();
  });

  it('refuses tokens that were made for another login', async () => {
    const { jar, asked } = await start('/');
    answer = await tokensWith('another-nonce');

    const response = await comeBack(request(`/login/callback?code=c1&state=${asked.get('state')}`, jar));

    expect(whereTo(response).searchParams.get('why')).toBe('refused');
  });

  it('says so when nothing was begun here, or it took too long', async () => {
    const response = await comeBack(request('/login/callback?code=c1&state=x', new CookieJar()));

    expect(whereTo(response).searchParams.get('why')).toBe('expired');
  });
});

describe('a login that goes on', () => {
  const old: Session = { accessToken: 'old', refreshToken: 'refresh-1', idToken: 'id-1', expiresAt: 0 };

  it('gets a new access token, and keeps what Keycloak does not send again', async () => {
    answer = async () => ({ status: 200, body: { access_token: 'new', token_type: 'Bearer', expires_in: 300 } });

    const renewed = await renew(old);

    expect(renewed).toMatchObject({ accessToken: 'new', refreshToken: 'refresh-1', idToken: 'id-1' });
    expect(renewed?.expiresAt).toBeGreaterThan(Date.now() / 1000 + 290);
  });

  it('is over when Keycloak says so, and not when Keycloak has a problem', async () => {
    answer = async () => ({ status: 400, body: { error: 'invalid_grant' } });
    expect(await renew(old)).toBeNull();

    answer = async () => ({ status: 503, body: {} });
    await expect(renew(old)).rejects.toThrow();
  });
});

describe('logging out', () => {
  it('forgets the login here and ends it at Keycloak', async () => {
    const jar = new CookieJar();
    await writeSession(jar, { accessToken: 'a', refreshToken: 'r', idToken: 'id-1', expiresAt: 0 });

    const response = await logOut(request('/logout', jar, 'POST'));

    expect(response.status).toBe(303);
    expect(whereTo(response).href).toContain(`${keycloak.url}/logout?`);
    expect(whereTo(response).searchParams.get('id_token_hint')).toBe('id-1');
    expect(whereTo(response).searchParams.get('post_logout_redirect_uri')).toBe(`${APP}/`);
    expect(whereTo(response).searchParams.get('ui_locales')).toBe('en');
    keep(jar, response);
    expect(jar.values.size).toBe(0);
  });

  it('changes nothing for a form on another site, which arrives without the cookies', async () => {
    const response = await logOut(request('/logout', new CookieJar(), 'POST'));

    expect(whereTo(response).href).toBe(`${APP}/`);
    expect(response.cookies.getAll()).toHaveLength(0);
  });
});

describe('a visitor of a demo', () => {
  const hint = async (as: string) =>
    whereTo(await logIn(request(`/login?as=${as}`, new CookieJar()))).searchParams.get('login_hint');

  it('finds the chosen name filled in', async () => {
    vi.stubEnv('DEMO', 'true');

    expect(await hint('dr.doe')).toBe('dr.doe');
    expect(await hint('somebody.else')).toBeNull();
  });

  it('is nobody that a clinic knows', async () => {
    vi.stubEnv('DEMO', 'false');

    expect(await hint('dr.doe')).toBeNull();
  });
});
