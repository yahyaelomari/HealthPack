'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import closed from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { cancel } from '../actions';
import styles from './cancel-form.module.css';

/** Closed at first, and it asks for a reason: nobody cancels with one slip of the thumb. */
export function CancelForm({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('patient.appointment');
  const [problem, submit, busy] = useActionState(cancel.bind(null, id), null);
  return (
    <details className={`${closed.closed} ${styles.cancel}`} open={problem ? true : undefined}>
      <summary>{t('cancel')}</summary>
      <form action={submit}>
        <label htmlFor="reason">{t('why')}</label>
        <textarea id="reason" name="reason" rows={2} maxLength={500} dir="auto" required />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          {t('cancelNow')}
        </button>
      </form>
    </details>
  );
}
