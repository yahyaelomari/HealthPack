import type { ReactNode } from 'react';
import styles from './card.module.css';

type Shade = 'white' | 'emerald' | 'cobalt' | 'saffron' | 'red';

/** A white sheet on the page. With a title it is a part of the page that can be found by it. */
export function Card({
  title,
  aside,
  shade = 'white',
  tight = false,
  children,
}: Readonly<{ title?: string; aside?: ReactNode; shade?: Shade; tight?: boolean; children: ReactNode }>) {
  const look = tight ? `${styles.card} ${styles.tight}` : styles.card;
  if (!title) {
    return (
      <div className={look} data-shade={shade}>
        {children}
      </div>
    );
  }
  return (
    <section className={look} data-shade={shade} aria-label={title}>
      <div className={styles.head}>
        <h2>{title}</h2>
        {aside}
      </div>
      {children}
    </section>
  );
}

/** Cards of the same kind, as many next to each other as fit. `least` is how narrow one may become. */
export function Cards({ least = 'medium', children }: Readonly<{ least?: 'small' | 'medium' | 'large'; children: ReactNode }>) {
  return (
    <div className={styles.cards} data-least={least}>
      {children}
    </div>
  );
}

/** What matters most, and next to it, or below it on a phone, the rest. */
export function Columns({ main, aside }: Readonly<{ main: ReactNode; aside: ReactNode }>) {
  return (
    <div className={styles.columns}>
      <div className={styles.main}>{main}</div>
      <div className={styles.aside}>{aside}</div>
    </div>
  );
}

/** Things below each other. */
export function Stack({ children }: Readonly<{ children: ReactNode }>) {
  return <div className={styles.stack}>{children}</div>;
}

/** Buttons and short texts next to each other. */
export function Row({ children, between = false }: Readonly<{ children: ReactNode; between?: boolean }>) {
  return <div className={between ? `${styles.row} ${styles.between}` : styles.row}>{children}</div>;
}
