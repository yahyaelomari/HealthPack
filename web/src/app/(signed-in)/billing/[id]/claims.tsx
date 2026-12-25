'use client';

import { type ReactNode, useActionState, useState } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import closed from '@/components/closed-form.module.css';
import fields from '@/components/fields.module.css';
import type { IconName } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { moneyIn } from '@/lib/money';
import type { Claim } from '@/lib/payments';
import { clinicTimes } from '@/lib/times';
import { StarCard } from '../../star-card';
import { answerClaim, submitClaim } from '../actions';

const LOOK: Record<Claim['status'], { icon: IconName; tone: Tone }> = {
  OPEN: { icon: 'clock', tone: 'saffron' },
  ACCEPTED: { icon: 'check', tone: 'emerald' },
  DENIED: { icon: 'cross', tone: 'red' },
};

/** What insurers were asked, with a place for the answer of the one that still thinks about it. */
export function Claims({
  claims,
  currency,
  zone,
  children,
}: Readonly<{ claims: Claim[]; currency: string; zone: string; children?: ReactNode }>) {
  const t = useTranslations('office.claim');
  const open = claims.filter(({ status }) => status === 'OPEN');
  return (
    <StarCard icon="shield" tone="cobalt" title={t(open.length > 0 ? 'ask' : 'title')}>
      {claims.length > 0 && (
        <Items>
          {claims.map((claim) => (
            <Item
              key={claim.id}
              lead={<Star {...LOOK[claim.status]} size={48} />}
              title={<bdi>{claim.insurer}</bdi>}
              about={<About claim={claim} currency={currency} zone={zone} />}
            />
          ))}
        </Items>
      )}
      {open.map(({ id, insurer }) => (
        <AnswerClaim key={id} id={id} insurer={insurer} currency={currency} />
      ))}
      {children}
    </StarCard>
  );
}

function About({
  claim: { status, submittedAt, coveredCents, memberNumber, reason },
  currency,
  zone,
}: Readonly<{ claim: Claim; currency: string; zone: string }>) {
  const t = useTranslations('office.claim');
  const locale = useLocale();
  const values = {
    date: clinicTimes(zone, locale).day(submittedAt),
    amount: moneyIn(locale)({ cents: coveredCents ?? 0, currency }),
  };
  return (
    <>
      <span>{t(status, values)}</span>
      <br />
      <span>{t('member', { number: memberNumber })}</span>
      {reason && (
        <>
          <br />
          <span>{t('said', { reason })}</span>
        </>
      )}
    </>
  );
}

/** The fields keep what was typed when the service refuses, so they are React's and not the form's. */
export function SubmitClaim({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('office.claim');
  const [problem, submit, busy] = useActionState(submitClaim.bind(null, id), null);
  const [insurer, setInsurer] = useState('');
  const [memberNumber, setMemberNumber] = useState('');
  return (
    <details className={`${closed.closed} ${closed.harmless}`} open={problem ? true : undefined}>
      <summary>{t('start')}</summary>
      <form action={submit}>
        <p>{t('about')}</p>
        <label htmlFor="insurer">{t('insurer')}</label>
        <input
          id="insurer"
          name="insurer"
          maxLength={200}
          dir="auto"
          required
          value={insurer}
          onChange={(event) => setInsurer(event.target.value)}
        />
        <label htmlFor="memberNumber">{t('memberNumber')}</label>
        <input
          id="memberNumber"
          name="memberNumber"
          maxLength={64}
          autoComplete="off"
          dir="ltr"
          required
          value={memberNumber}
          onChange={(event) => setMemberNumber(event.target.value)}
        />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.quiet} type="submit" disabled={busy}>
          {t('save')}
        </button>
      </form>
    </details>
  );
}

export function AnswerClaim({ id, insurer, currency }: Readonly<{ id: string; insurer: string; currency: string }>) {
  const t = useTranslations('office.claim.answer');
  const [problem, submit, busy] = useActionState(answerClaim.bind(null, id), null);
  const [pays, setPays] = useState(true);
  const [covered, setCovered] = useState('');
  const [reason, setReason] = useState('');
  return (
    <form className={closed.fields} action={submit}>
      <fieldset>
        <legend>{t('legend', { insurer })}</legend>
        <label className={fields.choice}>
          <input type="radio" name="decision" value="ACCEPTED" checked={pays} onChange={() => setPays(true)} />
          {t('pays')}
        </label>
        <label className={fields.choice}>
          <input type="radio" name="decision" value="DENIED" checked={!pays} onChange={() => setPays(false)} />
          {t('nothing')}
        </label>
      </fieldset>
      {pays && (
        <>
          <label htmlFor="covered">{t('covered', { currency })}</label>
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
      <label htmlFor="answer-reason">{t(pays ? 'reasonOptional' : 'reason')}</label>
      <textarea
        id="answer-reason"
        name="reason"
        rows={2}
        maxLength={500}
        dir="auto"
        required={!pays}
        value={reason}
        onChange={(event) => setReason(event.target.value)}
      />
      {problem && <ProblemNote problem={problem} />}
      <button className={button.main} type="submit" disabled={busy}>
        {t('save')}
      </button>
    </form>
  );
}
