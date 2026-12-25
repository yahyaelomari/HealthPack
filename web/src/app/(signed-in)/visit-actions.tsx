'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { type Step, takeStep } from './visit-steps';

/** The next step of one appointment in a practitioner's day. */
export function VisitAction({ id, step, about }: Readonly<{ id: string; step: Step; about: string }>) {
  const t = useTranslations();
  const [problem, take, busy] = useActionState(takeStep.bind(null, id, step), null);
  const label = t(`doctor.day.${step}`);
  return (
    <form action={take}>
      {/* Every row has the same button, so a screen reader needs to hear which one this is. */}
      <button
        className={step === 'confirm' ? button.main : button.quiet}
        type="submit"
        disabled={busy}
        aria-label={t('common.of', { name: label, value: about })}
      >
        {label}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
