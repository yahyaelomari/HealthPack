import type { createTranslator } from 'use-intl/core';
import type { Words } from './words';

/**
 * Every word of the app, by its whole name: t('visitType.VIRTUAL'). The same type on the server, from allWords(), and in
 * the browser, from useTranslations(). For helpers that both use.
 */
export type Speak = ReturnType<typeof createTranslator<Words>>;
