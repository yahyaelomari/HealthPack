import type { ReactNode } from 'react';
import styles from './wall.module.css';

/** A wall of tiles in the colours of whoever is logged in, with something in front of it. */
export function Wall({ size = 'medium', children }: Readonly<{ size?: 'small' | 'medium' | 'large'; children?: ReactNode }>) {
  return (
    <div className={styles.wall} data-size={size}>
      {children}
    </div>
  );
}
