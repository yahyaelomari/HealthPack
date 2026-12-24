'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import styles from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { setActive } from '../actions';

/** For a patient who moved away, for example. Nothing is ever deleted, so it can be taken back. */
export function CloseRecord({ id, active }: Readonly<{ id: string; active: boolean }>) {
  const [problem, submit, busy] = useActionState(setActive.bind(null, id, !active), null);
  return (
    // The key closes it again afterwards. Otherwise the second click of two would land on the opposite button
    <details key={String(active)} className={`${styles.closed} ${styles.harmless}`} open={problem ? true : undefined}>
      <summary>{active ? 'Close this record' : 'Open this record again'}</summary>
      <form action={submit}>
        <p>
          {active
            ? 'For somebody who doesn’t come here any more. Nothing new can be booked or written for them. Everything in the record stays, and you can open it again.'
            : 'For somebody who comes back. They can book again, and everything that was in the record is still there.'}
        </p>
        {problem && <ProblemNote problem={problem} />}
        <button className={button.quiet} type="submit" disabled={busy}>
          {active ? 'Close the record' : 'Open the record'}
        </button>
      </form>
    </details>
  );
}
