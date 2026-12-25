import { NextRequest } from 'next/server';
import { vi } from 'vitest';
import { GET as logIn } from '@/app/login/route';
import type { Answer } from '@/lib/answer';
import { idOf } from '@/preview/world';
import { CookieJar } from './cookies';

export const PAT = idOf('b', 1);
export const ELENA = idOf('b', 10);
export const DOE = idOf('c', 1);
/** A Thursday, before the clinic opens. */
export const MORNING = new Date('2026-12-24T07:00:00Z');

/** Logs in like a click on one of the cards. The cookies stay, and with them what was done before. */
export async function be(username: string, cookies: CookieJar) {
  const response = await logIn(new NextRequest(`http://localhost:3030/login?as=${username}&returnTo=/`));
  for (const { name, value, maxAge } of response.cookies.getAll()) {
    cookies.set(name, value, maxAge === undefined ? {} : { maxAge });
  }
}

/** A visitor of the preview, on that morning. Use it with next/headers mocked to return the cookies. */
export async function visit(username: string): Promise<CookieJar> {
  vi.useFakeTimers({ now: MORNING, toFake: ['Date'] });
  vi.stubEnv('PREVIEW', 'true');
  const cookies = new CookieJar();
  await be(username, cookies);
  return cookies;
}

export const pass = (seconds: number) => vi.setSystemTime(Date.now() + seconds * 1000);

export function good<T>(answer: Answer<T>): T {
  if (!answer.ok) {
    throw new Error(answer.problem.detail);
  }
  return answer.data;
}

export function form(values: Record<string, string>): FormData {
  const data = new FormData();
  Object.entries(values).forEach(([name, value]) => data.set(name, value));
  return data;
}
