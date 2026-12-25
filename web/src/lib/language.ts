import 'server-only';
import { cookies } from 'next/headers';
import { cache } from 'react';
import { FIRST_LANGUAGE, isLanguage, LANGUAGE_COOKIE, type Language } from '@/words/languages';

/** The language of whoever asked for this page. */
export const language = cache(async (): Promise<Language> => {
  const chosen = (await cookies()).get(LANGUAGE_COOKIE)?.value;
  return isLanguage(chosen) ? chosen : FIRST_LANGUAGE;
});
