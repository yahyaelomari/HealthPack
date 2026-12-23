import 'server-only';
import { seal, unseal } from './sealed';
import { settings } from './settings';

/** The tokens of one login. They stay on the server side: browser code never sees them. */
export interface Session {
  accessToken: string;
  refreshToken: string;
  idToken: string;
  /** When the access token stops working, in seconds since 1970. */
  expiresAt: number;
}

interface CookieOptions {
  httpOnly: true;
  secure: boolean;
  sameSite: 'lax';
  path: '/';
  maxAge?: number;
}

export interface CookieReader {
  get(name: string): { value: string } | undefined;
}

export interface CookieWriter {
  set(name: string, value: string, options: CookieOptions): unknown;
}

/** The longest a login lasts, the same as ssoSessionMaxLifespan in the realm. */
const LONGEST_SESSION = 10 * 60 * 60;

// A browser drops a cookie over 4096 bytes, and three tokens are longer than that.
const PART_SIZE = 3500;
const MOST_PARTS = 5;

export async function readSession(cookies: CookieReader): Promise<Session | null> {
  let sealed = '';
  for (let part = 0; part < MOST_PARTS; part++) {
    const value = cookies.get(partName(part))?.value;
    if (!value) {
      break;
    }
    sealed += value;
  }
  return unseal<Session>('session', sealed);
}

export async function writeSession(cookies: CookieWriter, session: Session): Promise<void> {
  const sealed = await seal('session', { ...session }, LONGEST_SESSION);
  if (sealed.length > PART_SIZE * MOST_PARTS) {
    throw new Error(`the session needs ${sealed.length} characters, more than its cookies hold`);
  }
  for (let part = 0; part < MOST_PARTS; part++) {
    const value = sealed.slice(part * PART_SIZE, (part + 1) * PART_SIZE);
    // A shorter session than the last one must not leave its old end behind.
    cookies.set(partName(part), value, value ? cookieOptions() : gone());
  }
}

export function clearSession(cookies: CookieWriter): void {
  for (let part = 0; part < MOST_PARTS; part++) {
    cookies.set(partName(part), '', gone());
  }
}

/** Without maxAge the cookie ends with the browser: clinics share computers. */
export function cookieOptions(maxAge?: number): CookieOptions {
  const options: CookieOptions = { httpOnly: true, secure: isHttps(), sameSite: 'lax', path: '/' };
  return maxAge === undefined ? options : { ...options, maxAge };
}

/** Over HTTPS the browser itself guarantees that no other site under the domain set the cookie. */
export function cookieName(name: string): string {
  return isHttps() ? `__Host-${name}` : name;
}

function partName(part: number): string {
  return cookieName(`healthpack-session.${part}`);
}

function gone(): CookieOptions {
  return cookieOptions(0);
}

function isHttps(): boolean {
  return settings().appUrl.startsWith('https://');
}
