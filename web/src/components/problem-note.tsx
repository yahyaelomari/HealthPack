import type { Problem } from '@/lib/answer';
import styles from './problem-note.module.css';

/** What went wrong, in the service's own words, with the number that finds it in the logs. */
export function ProblemNote({ problem }: Readonly<{ problem: Problem }>) {
  return (
    <div className={styles.note} role="alert">
      <p>{problem.detail}</p>
      {problem.status === 401 && (
        <p>
          <a href="/login">Log in again</a>
        </p>
      )}
      {problem.correlationId && (
        <p className={styles.reference}>
          Reference for the help desk: <code>{problem.correlationId}</code>
        </p>
      )}
    </div>
  );
}
