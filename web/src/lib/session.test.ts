import { randomBytes } from 'node:crypto';
import { describe, expect, it, vi } from 'vitest';
import { CookieJar } from '../../test/cookies';
import { seal, unseal } from './sealed';
import { clearSession, cookieName, cookieOptions, readSession, type Session, writeSession } from './session';

const session = (tokenLength: number): Session => ({
  accessToken: randomBytes(tokenLength).toString('hex'),
  refreshToken: 'refresh',
  idToken: 'id',
  expiresAt: 1_800_000_000,
});

describe('a session in cookies', () => {
  it('comes back as it went in, spread over cookies that a browser accepts', async () => {
    const jar = new CookieJar();
    const long = session(2500);

    await writeSession(jar, long);

    expect(await readSession(jar)).toMatchObject(long);
    expect(jar.values.size).toBeGreaterThan(1);
    for (const [name, value] of jar.values) {
      expect(name.length + value.length).toBeLessThan(4000);
      expect(value).not.toContain(long.accessToken.slice(0, 20));
    }
  });

  it('leaves nothing of a longer one behind', async () => {
    const jar = new CookieJar();
    await writeSession(jar, session(2500));
    const short = session(10);

    await writeSession(jar, short);

    expect(await readSession(jar)).toMatchObject(short);
    clearSession(jar);
    expect(jar.values.size).toBe(0);
    expect(await readSession(jar)).toBeNull();
  });

  it('is refused rather than cut off when it is too long', async () => {
    await expect(writeSession(new CookieJar(), session(12_000))).rejects.toThrow('more than its cookies hold');
  });

  it('does not open after a change, or with another secret', async () => {
    const jar = new CookieJar();
    await writeSession(jar, session(10));
    const name = 'healthpack-session.0';
    const sealed = jar.values.get(name) ?? '';

    const middle = Math.floor(sealed.length / 2);
    const other = sealed[middle] === 'A' ? 'B' : 'A';
    jar.values.set(name, sealed.slice(0, middle) + other + sealed.slice(middle + 1));
    expect(await readSession(jar)).toBeNull();

    jar.values.set(name, sealed);
    expect(await readSession(jar)).not.toBeNull();
    vi.stubEnv('SESSION_SECRET', 'another-secret-that-is-also-long-enough');
    expect(await readSession(jar)).toBeNull();
  });
});

describe('a sealed value', () => {
  it('opens only for what it was made for', async () => {
    const sealed = await seal('login', { state: 'abc' }, 60);

    expect(await unseal('login', sealed)).toMatchObject({ state: 'abc' });
    expect(await unseal('session', sealed)).toBeNull();
  });

  it('stops opening after its time', async () => {
    expect(await unseal('login', await seal('login', {}, -1))).toBeNull();
  });

  it('needs a secret that is long enough', async () => {
    vi.stubEnv('SESSION_SECRET', 'short');

    await expect(seal('login', {}, 60)).rejects.toThrow('SESSION_SECRET');
  });
});

describe('cookie settings', () => {
  it('are strict over HTTPS and still work on a local computer', () => {
    expect(cookieOptions()).toEqual({ httpOnly: true, secure: false, sameSite: 'lax', path: '/' });
    expect(cookieName('x')).toBe('x');

    vi.stubEnv('APP_URL', 'https://healthpack.example/');
    expect(cookieOptions(60)).toEqual({ httpOnly: true, secure: true, sameSite: 'lax', path: '/', maxAge: 60 });
    expect(cookieName('x')).toBe('__Host-x');
  });
});
