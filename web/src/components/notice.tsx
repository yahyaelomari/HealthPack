import type { ReactNode } from 'react';
import styles from './notice.module.css';

/** A page that says one thing, for when there is nothing else to show. */
export function Notice({ title, children }: Readonly<{ title: string; children: ReactNode }>) {
  return (
    <main className={styles.page}>
      <div className={styles.card}>
        <h1>{title}</h1>
        {children}
      </div>
    </main>
  );
}
