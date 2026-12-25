import { expect, it, vi } from 'vitest';
import { CookieJar } from '../../test/cookies';
import { directionOf } from '@/words/languages';

vi.unmock('@/lib/language');
const jar = vi.hoisted(() => ({ current: undefined as unknown }));
vi.mock('next/headers', () => ({ cookies: async () => jar.current }));

async function languageWith(chosen: string | null) {
  const cookies = new CookieJar();
  if (chosen !== null) {
    cookies.set('healthpack-language', chosen, {});
  }
  jar.current = cookies;
  const { language } = await import('./language');
  return language();
}

it('is Arabic until somebody chooses another one', async () => {
  expect(await languageWith(null)).toBe('ar');
  expect(await languageWith('en')).toBe('en');
  expect(await languageWith('de')).toBe('ar');
});

it('Arabic is written from right to left, the others are not', () => {
  expect([directionOf('ar'), directionOf('fr'), directionOf('en')]).toEqual(['rtl', 'ltr', 'ltr']);
});
