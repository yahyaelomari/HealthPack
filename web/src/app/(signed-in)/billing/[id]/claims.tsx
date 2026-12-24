'use client';

import { useActionState, useState } from 'react';
import button from '@/components/button.module.css';
import fields from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { inWords } from '@/lib/money';
import type { Claim } from '@/lib/payments';
import { answerClaim, submitClaim } from '../actions';
import styles from '../billing.module.css';

/** What insurers were asked, with a place for the answer of the one that still thinks about it. */
export function Claims({ claims, currency }: Readonly<{ claims: Claim[]; currency: string }>) {
  return (
    <ul className={styles.claims}>
      {claims.map((claim) => (
        <li key={claim.id}>
          <p>
            <strong>{claim.insurer}</strong>, member number {claim.memberNumber}: {answerInWords(claim, currency)}
          </p>
          {claim.reason && <p>They say: {claim.reason}</p>}
          {claim.status === 'OPEN' && <AnswerClaim id={claim.id} insurer={claim.insurer} currency={currency} />}
        </li>
      ))}
    </ul>
  );
}

function answerInWords({ status, coveredCents }: Claim, currency: string): string {
  switch (status) {
    case 'OPEN':
      return 'no answer yet';
    case 'DENIED':
      return 'pays nothing';
    case 'ACCEPTED':
      return `pays ${inWords({ cents: coveredCents ?? 0, currency })}`;
  }
}

/** The fields keep what was typed when the service refuses, so they are React's and not the form's. */
export function SubmitClaim({ id }: Readonly<{ id: string }>) {
  const [problem, submit, busy] = useActionState(submitClaim.bind(null, id), null);
  const [insurer, setInsurer] = useState('');
  const [memberNumber, setMemberNumber] = useState('');
  return (
    <details className={`${fields.closed} ${fields.harmless}`} open={problem ? true : undefined}>
      <summary>Ask an insurer to pay</summary>
      <form action={submit}>
        <p>Until their answer is entered here, the patient can’t pay this invoice.</p>
        <label htmlFor="insurer">Insurer</label>
        <input
          id="insurer"
          name="insurer"
          maxLength={200}
          required
          value={insurer}
          onChange={(event) => setInsurer(event.target.value)}
        />
        <label htmlFor="memberNumber">The patient’s number there</label>
        <input
          id="memberNumber"
          name="memberNumber"
          maxLength={64}
          autoComplete="off"
          required
          value={memberNumber}
          onChange={(event) => setMemberNumber(event.target.value)}
        />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.quiet} type="submit" disabled={busy}>
          Save the claim
        </button>
      </form>
    </details>
  );
}

export function AnswerClaim({ id, insurer, currency }: Readonly<{ id: string; insurer: string; currency: string }>) {
  const [problem, submit, busy] = useActionState(answerClaim.bind(null, id), null);
  const [pays, setPays] = useState(true);
  const [covered, setCovered] = useState('');
  const [reason, setReason] = useState('');
  return (
    <form className={fields.fields} action={submit}>
      <fieldset>
        <legend>What does {insurer} answer?</legend>
        <label>
          <input type="radio" name="decision" value="ACCEPTED" checked={pays} onChange={() => setPays(true)} /> They pay
        </label>
        <label>
          <input type="radio" name="decision" value="DENIED" checked={!pays} onChange={() => setPays(false)} /> They pay
          nothing
        </label>
      </fieldset>
      {pays && (
        <>
          <label htmlFor="covered">How much, in {currency}</label>
          <input
            id="covered"
            name="covered"
            type="number"
            min="0.01"
            step="0.01"
            required
            value={covered}
            onChange={(event) => setCovered(event.target.value)}
          />
        </>
      )}
      <label htmlFor="answer-reason">Their reason, which the patient sees too{pays && ' (optional)'}</label>
      <textarea
        id="answer-reason"
        name="reason"
        rows={2}
        maxLength={500}
        required={!pays}
        value={reason}
        onChange={(event) => setReason(event.target.value)}
      />
      {problem && <ProblemNote problem={problem} />}
      <button className={button.main} type="submit" disabled={busy}>
        Save the answer
      </button>
    </form>
  );
}
