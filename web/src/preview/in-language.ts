import type { Language } from '@/words/languages';
import { WRITTEN } from './written';

const BY_ENGLISH = new Map(WRITTEN.map((one) => [one.en, one]));

/**
 * What the invented people of the preview wrote, in the visitor's language. Whatever visitors write themselves stays as
 * it is, unless it is one of these sentences to the letter.
 */
export function inLanguage<T>(body: T, language: Language): T {
  return language === 'en' ? body : (retold(body, language) as T);
}

function retold(value: unknown, language: Exclude<Language, 'en'>): unknown {
  if (typeof value === 'string') {
    return value
      .split('\n\n')
      .map((paragraph) => BY_ENGLISH.get(paragraph)?.[language] ?? paragraph)
      .join('\n\n');
  }
  if (Array.isArray(value)) {
    return value.map((one) => retold(one, language));
  }
  return value !== null && typeof value === 'object'
    ? Object.fromEntries(Object.entries(value).map(([name, one]) => [name, retold(one, language)]))
    : value;
}
