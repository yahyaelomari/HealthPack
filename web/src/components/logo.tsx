import { STAR } from './star';
import styles from './logo.module.css';

export function Logo() {
  return (
    <span className={styles.logo} dir="ltr">
      <svg width="40" height="40" viewBox="0 0 100 100" aria-hidden="true">
        <path className={styles.tile} d={STAR} />
        <path className={styles.cross} d="M42 26h16v16h16v16H58v16H42V58H26V42h16z" />
      </svg>
      HealthPack
    </span>
  );
}
