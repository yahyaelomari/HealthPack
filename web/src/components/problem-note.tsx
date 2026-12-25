'use client';

import { useTranslations } from 'use-intl';
import type { Problem } from '@/lib/answer';
import { Star } from './star';
import styles from './problem-note.module.css';

/** What went wrong, with the number that finds it in the logs. */
export function ProblemNote({ problem }: Readonly<{ problem: Problem }>) {
  const t = useTranslations('problem');
  return (
    <div className={styles.note} role="alert">
      <Star icon="alert" tone="red" size={44} />
      <div>
        <p className={styles.detail}>{problem.detail}</p>
        {problem.original && (
          <p className={styles.original}>
            {t('original')}{' '}
            <span lang="en" dir="ltr">
              {problem.original}
            </span>
          </p>
        )}
        {problem.status === 401 && (
          <p>
            <a href="/login">{t('logInAgain')}</a>
          </p>
        )}
        {problem.correlationId && (
          <p className={styles.reference}>
            {t('reference')} <code dir="ltr">{problem.correlationId}</code>
          </p>
        )}
      </div>
    </div>
  );
}
