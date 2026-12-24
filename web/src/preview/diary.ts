import 'server-only';
import { deflateRawSync, inflateRawSync } from 'node:zlib';
import { CompactEncrypt, compactDecrypt } from 'jose';
import { type CookieReader, cookieName, cookieOptions, type CookieWriter } from '@/lib/session';
import { secretKey } from '@/lib/sealed';

/** One thing that a visitor did, with everything that is needed to do it again. */
export interface Deed {
  at: string;
  who: string;
  method: string;
  path: string;
  body?: unknown;
  seen?: number;
}

/**
 * What one visitor did, since they came. It is kept in their own browser and played again for every request, so that the
 * preview needs no database and nobody sees what somebody else wrote.
 */
export interface Diary {
  day: string;
  deeds: Deed[];
}

const HOURS_KEPT = 24;
const PART_SIZE = 3500;
/** Together with the login they have to stay under 16 KB, the most that Vercel takes in one header. */
const MOST_PARTS = 3;

const partName = (part: number) => cookieName(`healthpack-preview.${part}`);

export async function readDiary(cookies: CookieReader): Promise<Diary | null> {
  let sealed = '';
  for (let part = 0; part < MOST_PARTS; part++) {
    sealed += cookies.get(partName(part))?.value ?? '';
  }
  if (!sealed) {
    return null;
  }
  try {
    const { plaintext } = await compactDecrypt(sealed, await secretKey());
    return JSON.parse(inflateRawSync(plaintext).toString('utf8')) as Diary;
  } catch {
    // Changed by hand, or sealed with an old secret. Starting over is all that can be done
    return null;
  }
}

/** False when there is no room for it any more. Then nothing was changed. */
export async function writeDiary(cookies: CookieWriter, diary: Diary): Promise<boolean> {
  const sealed = await new CompactEncrypt(deflateRawSync(JSON.stringify(diary)))
    .setProtectedHeader({ alg: 'dir', enc: 'A256GCM' })
    .encrypt(await secretKey());
  if (sealed.length > PART_SIZE * MOST_PARTS) {
    return false;
  }
  for (let part = 0; part < MOST_PARTS; part++) {
    const value = sealed.slice(part * PART_SIZE, (part + 1) * PART_SIZE);
    cookies.set(partName(part), value, cookieOptions(value ? HOURS_KEPT * 60 * 60 : 0));
  }
  return true;
}

export function clearDiary(cookies: CookieWriter): void {
  for (let part = 0; part < MOST_PARTS; part++) {
    cookies.set(partName(part), '', cookieOptions(0));
  }
}
