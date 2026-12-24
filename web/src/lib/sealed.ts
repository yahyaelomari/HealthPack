import 'server-only';
import { EncryptJWT, jwtDecrypt, type JWTPayload } from 'jose';
import { settings } from './settings';

/** What a sealed value is for. One made for a purpose doesn't open for another. */
type Purpose = 'session' | 'login';

/** Encrypts a value so that a browser can keep it without reading or changing it. */
export async function seal(purpose: Purpose, value: JWTPayload, seconds: number): Promise<string> {
  return new EncryptJWT(value)
    .setProtectedHeader({ alg: 'dir', enc: 'A256GCM' })
    .setAudience(purpose)
    .setIssuedAt()
    .setExpirationTime(`${seconds}s`)
    .encrypt(await secretKey());
}

/** The value, or null when it is missing, too old, changed, or sealed with another secret. */
export async function unseal<T>(purpose: Purpose, sealed: string | undefined): Promise<T | null> {
  if (!sealed) {
    return null;
  }
  const secret = await secretKey();
  try {
    const { payload } = await jwtDecrypt(sealed, secret, { audience: purpose });
    return payload as T;
  } catch {
    return null;
  }
}

/** Made from SESSION_SECRET. For other things that a browser keeps, but can't read. */
export async function secretKey(): Promise<Uint8Array> {
  const secret = new TextEncoder().encode(settings().sessionSecret);
  return new Uint8Array(await crypto.subtle.digest('SHA-256', secret));
}
