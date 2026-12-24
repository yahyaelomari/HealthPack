'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import styles from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { recordDeath } from '../../patients/actions';

/** Closed at first, and it says what follows, because there is no way back. `today` is the day at the clinic. */
export function RecordDeath({ id, name, today }: Readonly<{ id: string; name: string; today: string }>) {
  const [result, submit, busy] = useActionState(recordDeath.bind(null, id), null);
  if (result?.recorded) {
    return <p role="status">The death of {name} is recorded.</p>;
  }
  const problem = result?.problem;
  return (
    <details className={styles.closed} open={problem ? true : undefined}>
      <summary>Record a death</summary>
      <form action={submit}>
        <p>
          The coming appointments of {name} are cancelled, and nobody gets a message about them. This can’t be taken
          back.
        </p>
        <label htmlFor="dateOfDeath">Date of death</label>
        <input id="dateOfDeath" name="dateOfDeath" type="date" max={today} required />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          Record the death
        </button>
      </form>
    </details>
  );
}
