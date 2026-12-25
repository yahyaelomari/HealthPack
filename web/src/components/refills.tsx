import { STAR } from './star';
import styles from './refills.module.css';

/** One star for each time a drug can still be picked up, and an empty one for each time it was. `label` says it. */
export function Refills({ used, left, label }: Readonly<{ used: number; left: number; label: string }>) {
  const all = Array.from({ length: Math.min(used + left, MOST) }, (_, at) => at < left);
  return (
    <span className={styles.refills} role="img" aria-label={label}>
      {all.map((still, at) => (
        <svg key={at} className={still ? styles.left : styles.used} width="26" height="26" viewBox="0 0 100 100" aria-hidden="true">
          <path d={STAR} />
        </svg>
      ))}
    </span>
  );
}

/** More than these are no longer seen at one look. */
const MOST = 12;
