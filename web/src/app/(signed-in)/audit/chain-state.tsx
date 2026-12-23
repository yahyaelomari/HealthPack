'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { checkNow } from './actions';
import styles from './audit.module.css';

export interface Check {
  /** "Wednesday 23 December at 2:00" */
  when: string;
  /** How many entries are right, counted from the first. */
  entries: number;
  brokenAt: number | null;
  problem: string | null;
}

/** Whether somebody changed the log behind the application's back. */
export function ChainState({ check }: Readonly<{ check: Check | null }>) {
  const [problem, start, busy] = useActionState(checkNow, null);
  return (
    <section className={styles.check} aria-label="Is the log complete?" data-broken={check?.brokenAt != null}>
      <div aria-live="polite">
        <Finding check={check} />
      </div>
      <form action={start}>
        <button className={button.quiet} type="submit" disabled={busy}>
          {busy ? 'Checking…' : 'Check now'}
        </button>
      </form>
      {problem && <ProblemNote problem={problem} />}
    </section>
  );
}

function Finding({ check }: Readonly<{ check: Check | null }>) {
  if (!check) {
    return <p>The log hasn’t been checked yet.</p>;
  }
  const { when, entries, brokenAt, problem } = check;
  if (brokenAt === null) {
    return (
      <p>
        <strong>Nothing was changed or removed.</strong> {counted(entries)} checked on {when}.
      </p>
    );
  }
  return (
    <p>
      <strong>
        Entry {brokenAt.toLocaleString('en-GB')} is {problem}.
      </strong>{' '}
      {entries > 0 && `The ${counted(entries)} before it can be trusted. `}Found on {when}. HealthPack itself never does
      that, so leave the database as it is and find out who did.
    </p>
  );
}

const counted = (entries: number) => `${entries.toLocaleString('en-GB')} ${entries === 1 ? 'entry' : 'entries'}`;
