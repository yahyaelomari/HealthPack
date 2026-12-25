import type { ReactNode } from 'react';
import { LanguageSwitch } from './language-switch';
import { Logo } from './logo';
import styles from './notice.module.css';

/** What the picture next to the words shows: a wall without one of its tiles, or a whole one. */
export type Picture = 'missing' | 'fallen' | 'late' | 'patient' | 'doctor';

/** A page that says one thing, for when there is nothing else to show. */
export function Notice({
  title,
  picture = 'missing',
  children,
}: Readonly<{ title: string; picture?: Picture; children: ReactNode }>) {
  return (
    <div className={styles.page}>
      <main className={styles.words}>
        <div className={styles.top}>
          <Logo />
          <LanguageSwitch />
        </div>
        <div className={styles.text}>
          <h1>{title}</h1>
          {children}
        </div>
      </main>
      <div className={styles.picture} data-picture={picture} />
    </div>
  );
}
