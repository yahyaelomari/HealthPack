import type { Words } from './words';

/** useTranslations then knows every word there is, and a typing mistake doesn't compile. */
declare module 'use-intl' {
  interface AppConfig {
    Messages: Words;
  }
}
