'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import styles from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { cancel } from '../actions';

/** Closed at first, and it asks for a reason: nobody cancels with one slip of the thumb. */
export function CancelForm({ id }: Readonly<{ id: string }>) {
  const [problem, submit, busy] = useActionState(cancel.bind(null, id), null);
  return (
    <details className={styles.closed} open={problem ? true : undefined}>
      <summary>Cancel this appointment</summary>
      <form action={submit}>
        <label htmlFor="reason">Why can’t you come?</label>
        <textarea id="reason" name="reason" rows={2} maxLength={500} required />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          Cancel the appointment
        </button>
      </form>
    </details>
  );
}
