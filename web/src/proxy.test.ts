import { NextRequest, type NextResponse } from 'next/server';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CookieJar } from '../test/cookies';
import { renew } from './lib/keycloak';
import { readSession, type Session, writeSession } from './lib/session';
import { proxy } from './proxy';

vi.mock('./lib/keycloak', () => ({ renew: vi.fn() }));

const now = () => Math.floor(Date.now() / 1000);
const session = (secondsLeft: number, accessToken = 'old'): Session => ({
  accessToken,
  refreshToken: 'refresh',
  idToken: 'id',
  expiresAt: now() + secondsLeft,
});

async function open(path: string, holder: Session | null, method = 'GET', more: Record<string, string> = {}) {
  const jar = new CookieJar();
  if (holder) {
    await writeSession(jar, holder);
  }
  const cookie = [...jar.values].map(([name, value]) => `${name}=${value}`).join('; ');
  return proxy(new NextRequest(`http://internal:3030${path}`, { method, headers: { cookie, accept: 'text/html', ...more } }));
}

const goesOn = (response: NextResponse) => response.headers.get('x-middleware-next') === '1';

beforeEach(() => {
  vi.mocked(renew).mockReset();
});

describe('without a login', () => {
  it('leads to the login and remembers the page, at the public address', async () => {
    const response = await open('/book?from=2026-12-24', null);

    expect(response.status).toBe(303);
    expect(response.headers.get('location')).toBe(
      'http://localhost:3030/login?returnTo=%2Fbook%3Ffrom%3D2026-12-24',
    );
  });

  it('shows the visitors of a demo the logins first', async () => {
    vi.stubEnv('DEMO', 'true');

    expect((await open('/results', null)).headers.get('location')).toBe(
      'http://localhost:3030/login/visitor?returnTo=%2Fresults',
    );

    vi.unstubAllEnvs();
  });

  it("doesn't promise to repeat a form", async () => {
    expect((await open('/book', null, 'POST')).headers.get('location')).toBe('http://localhost:3030/login');
  });

  it('begins no login for a page that only listens for changes', async () => {
    expect((await open('/records/x1/changes', null, 'GET', { accept: 'text/event-stream' })).status).toBe(401);
  });

  it('lets a button of an open page find out for itself, because it could not follow to the login', async () => {
    expect(goesOn(await open('/visits/v1', null, 'POST', { 'next-action': 'a1' }))).toBe(true);
    expect(goesOn(await open('/visits/v1', null, 'GET', { 'next-action': 'a1' }))).toBe(false);
  });

  it.each(['/login', '/login/callback?code=1', '/logout', '/language'])('leaves %s open', async (path) => {
    expect(goesOn(await open(path, null))).toBe(true);
  });

  it('does not take a page for the login because its name starts the same', async () => {
    expect(goesOn(await open('/logins', null))).toBe(false);
  });
});

describe('with a login', () => {
  it('lets the page open, with a policy that allows only marked scripts', async () => {
    const first = await open('/', session(200));
    const second = await open('/', session(200));

    expect(goesOn(first)).toBe(true);
    expect(renew).not.toHaveBeenCalled();
    const policy = first.headers.get('content-security-policy') ?? '';
    expect(policy).toMatch(/script-src 'self' 'nonce-[\w+/=]{20,}' 'strict-dynamic';/);
    expect(policy).toContain("form-action 'self' http://localhost:8580 https://checkout.stripe.com;");
    expect(policy).not.toBe(second.headers.get('content-security-policy'));
  });

  it('renews a token about to end, for this page and for the browser', async () => {
    vi.mocked(renew).mockResolvedValue(session(300, 'new'));

    const response = await open('/', session(10));

    expect(goesOn(response)).toBe(true);
    expect(await readSession(response.cookies)).toMatchObject({ accessToken: 'new' });
    const seenByThePage = new NextRequest('http://internal/', {
      headers: { cookie: response.headers.get('x-middleware-request-cookie') ?? '' },
    });
    expect(await readSession(seenByThePage.cookies)).toMatchObject({ accessToken: 'new' });
  });

  it('asks to log in again when Keycloak has ended the login', async () => {
    vi.mocked(renew).mockResolvedValue(null);

    const response = await open('/appointments', session(10));

    expect(response.headers.get('location')).toContain('/login?returnTo=%2Fappointments');
    expect(response.cookies.get('healthpack-session.0')).toMatchObject({ value: '', maxAge: 0 });
  });

  it('clears a login that has ended, also when a button of an open page finds out', async () => {
    vi.mocked(renew).mockResolvedValue(null);

    const response = await open('/visits/v1', session(10), 'POST', { 'next-action': 'a1' });

    expect(goesOn(response)).toBe(true);
    expect(response.cookies.get('healthpack-session.0')).toMatchObject({ value: '', maxAge: 0 });
  });

  it('keeps the login when Keycloak only does not answer', async () => {
    vi.mocked(renew).mockRejectedValue(new Error('connect refused'));

    const response = await open('/', session(10));

    expect(goesOn(response)).toBe(true);
    expect(response.cookies.getAll()).toHaveLength(0);
  });
});
