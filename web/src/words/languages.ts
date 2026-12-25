export const LANGUAGES = ['ar', 'fr', 'en'] as const;

export type Language = (typeof LANGUAGES)[number];

/** For everybody who hasn't chosen one. */
export const FIRST_LANGUAGE: Language = 'ar';

export const LANGUAGE_COOKIE = 'healthpack-language';

/** Each in its own words, because somebody who can't read this page has to find theirs. */
export const OWN_NAME: Record<Language, string> = { ar: 'العربية', fr: 'Français', en: 'English' };

/** How days, numbers and money are written. Arabic as in Morocco: دجنبر for December, and the digits 0 to 9. */
export const LOCALE: Record<Language, string> = { ar: 'ar-MA-u-nu-latn', fr: 'fr-FR', en: 'en-GB' };

export const directionOf = (language: Language): 'rtl' | 'ltr' => (language === 'ar' ? 'rtl' : 'ltr');

export const isLanguage = (text: unknown): text is Language => LANGUAGES.some((language) => language === text);
