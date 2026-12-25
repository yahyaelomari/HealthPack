import { NextRequest } from 'next/server';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { LANGUAGE_COOKIE } from '@/words/languages';
import { POST } from './route';

const APP = 'https://health.example';

beforeEach(() => {
  vi.stubEnv('APP_URL', APP);
});

function choose(language: string | null, referer: string | null) {
  const body = new URLSearchParams(language === null ? {} : { language });
  return POST(new NextRequest(`${APP}/language`, { method: 'POST', body, headers: referer ? { referer } : {} }));
}

describe('choosing a language', () => {
  it('is remembered for a year, and shows the same page again', async () => {
    const response = await choose('fr', `${APP}/results?page=2`);

    expect(response.status).toBe(303);
    expect(response.headers.get('location')).toBe(`${APP}/results?page=2`);
    expect(response.cookies.get(LANGUAGE_COOKIE)).toMatchObject({
      value: 'fr',
      httpOnly: true,
      sameSite: 'lax',
      secure: true,
      maxAge: 31_536_000,
    });
  });

  it.each([null, 'https://elsewhere.example/results', 'not an address', `${APP}//elsewhere.example`])(
    'never leads to another site: %s',
    async (referer) => {
      expect((await choose('ar', referer)).headers.get('location')).toBe(`${APP}/`);
    },
  );

  it.each(['de', '', null])('changes nothing for one that this app does not speak: %s', async (language) => {
    const response = await choose(language, `${APP}/home`);

    expect(response.headers.get('location')).toBe(`${APP}/home`);
    expect(response.cookies.get(LANGUAGE_COOKIE)).toBeUndefined();
  });
});
