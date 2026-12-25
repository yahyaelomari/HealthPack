import Link from 'next/link';
import type { ReactNode } from 'react';
import styles from './items.module.css';

/** A list whose entries have a tile, a few words and something at the end. */
export function Items({ children, label }: Readonly<{ children: ReactNode; label?: string }>) {
  return (
    <ul className={styles.items} aria-label={label}>
      {children}
    </ul>
  );
}

interface ItemProps {
  lead?: ReactNode;
  title: ReactNode;
  about?: ReactNode;
  /** The whole entry leads there. Without it, only what is in it can be pressed. */
  href?: string;
  shade?: 'red' | 'saffron' | undefined;
  children?: ReactNode;
}

export function Item({ lead, title, about, href, shade, children }: Readonly<ItemProps>) {
  const inside = (
    <>
      {lead}
      <span className={styles.words}>
        <strong>{title}</strong>
        {about && <span>{about}</span>}
      </span>
      {children && <span className={styles.end}>{children}</span>}
    </>
  );
  return (
    <li>
      {href ? (
        <Link className={styles.item} data-shade={shade} href={href}>
          {inside}
        </Link>
      ) : (
        <div className={styles.item} data-shade={shade}>
          {inside}
        </div>
      )}
    </li>
  );
}
