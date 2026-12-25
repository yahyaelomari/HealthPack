import ar from './ar';
import en from './en';
import fr from './fr';
import type { Language } from './languages';

/** English decides which words there are. The others don't compile when one is missing. */
export type Words = typeof en;

export const WORDS: Record<Language, Words> = { ar, fr, en };
