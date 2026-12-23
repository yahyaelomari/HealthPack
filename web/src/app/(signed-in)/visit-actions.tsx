'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { type Step, takeStep } from './visit-steps';

const LABEL: Record<Step, string> = { confirm: 'Confirm', complete: 'Mark as done' };

/** The next step of one appointment in a practitioner's day. */
export function VisitAction({ id, step, about }: Readonly<{ id: string; step: Step; about: string }>) {
  const [problem, take, busy] = useActionState(takeStep.bind(null, id, step), null);
  return (
    <form action={take}>
      {/* Every row has the same button, so a screen reader needs to hear which one this is. */}
      <button className={button.quiet} type="submit" disabled={busy} aria-label={`${LABEL[step]}: ${about}`}>
        {LABEL[step]}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
