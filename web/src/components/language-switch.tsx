'use client';

import { useLocale, useTranslations } from 'use-intl';
import { LANGUAGES, LOCALE, OWN_NAME } from '@/words/languages';
import { Icon } from './icon';
import styles from './language-switch.module.css';

/** The three languages, each in its own words. `menu` hides them behind the current one, for where there is little room. */
export function LanguageSwitch({ menu = false }: Readonly<{ menu?: boolean }>) {
  const t = useTranslations();
  const locale = useLocale();
  const current = LANGUAGES.find((language) => LOCALE[language] === locale);
  const form = (
    <form className={styles.languages} action="/language" method="post" aria-label={t('frame.language')}>
      {LANGUAGES.map((language) => (
        <button key={language} type="submit" name="language" value={language} lang={language} aria-pressed={language === current}>
          {OWN_NAME[language]}
        </button>
      ))}
    </form>
  );
  if (!menu) {
    return form;
  }
  return (
    <details className={styles.menu}>
      {/* On a phone only the globe is there to see */}
      <summary aria-label={t('common.of', { name: t('frame.language'), value: current ? OWN_NAME[current] : '' })}>
        <Icon name="globe" />
        <span>{current && OWN_NAME[current]}</span>
      </summary>
      {form}
    </details>
  );
}
