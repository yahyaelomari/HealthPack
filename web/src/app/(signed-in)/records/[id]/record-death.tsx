'use client';

import { type ReactNode, useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import styles from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { recordDeath } from '../../patients/actions';

/** Closed at first, and it says what follows, because there is no way back. `today` is the day at the clinic. */
export function RecordDeath({ id, name, today }: Readonly<{ id: string; name: string; today: string }>) {
  const t = useTranslations('doctor.death');
  const [result, submit, busy] = useActionState(recordDeath.bind(null, id), null);
  const who = (chunks: ReactNode) => <bdi>{chunks}</bdi>;
  if (result?.recorded) {
    return <p role="status">{t.rich('done', { name, who })}</p>;
  }
  const problem = result?.problem;
  return (
    <details className={styles.closed} open={problem ? true : undefined}>
      <summary>{t('open')}</summary>
      <form action={submit}>
        <p>{t.rich('warning', { name, who })}</p>
        <label htmlFor="dateOfDeath">{t('date')}</label>
        <input id="dateOfDeath" name="dateOfDeath" type="date" max={today} required />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          {t('submit')}
        </button>
      </form>
    </details>
  );
}
