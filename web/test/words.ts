import { createTranslator } from 'use-intl/core';
import { LOCALE } from '@/words/languages';
import type { Speak } from '@/words/speak';
import { WORDS, type Words } from '@/words/words';

/** The words of the app in English, for helpers that take them. */
export const english: Speak = createTranslator<Words>({ locale: LOCALE.en, messages: WORDS.en });
