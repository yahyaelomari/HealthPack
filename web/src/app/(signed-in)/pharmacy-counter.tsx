'use client';

import { type ReactNode, useRef, useState, useTransition } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { Refills } from '@/components/refills';
import { NameStar, Star, toneOf } from '@/components/star';
import type { Answer, Problem } from '@/lib/answer';
import type { PatientSummary } from '@/lib/practice';
import { clinicTimes } from '@/lib/times';
import { PatientSearch } from './patient-search';
import { handOut, type OpenPrescription, openPrescriptions } from './pharmacy-actions';
import styles from './pharmacy-counter.module.css';

/** Whom the pharmacist chose, and how the search tells them apart from others with the same name. */
interface Chosen {
  patient: PatientSummary;
  born: string;
}

/** Names of drugs and people keep their own direction inside a sentence. */
const own = (chunks: ReactNode) => <bdi>{chunks}</bdi>;

/** Find the person at the counter, see what is ready for them, hand it out. */
export function PharmacyCounter({ zone }: Readonly<{ zone: string }>) {
  const t = useTranslations();
  const [chosen, setChosen] = useState<Chosen | null>(null);
  const [found, setFound] = useState<Answer<OpenPrescription[]> | null>(null);
  const [handedOut, setHandedOut] = useState<string | null>(null);
  const [busy, start] = useTransition();
  const load = (one: Chosen, done: string | null = null) =>
    start(async () => {
      const answer = await openPrescriptions(one.patient.id);
      setChosen(one);
      setFound(answer);
      setHandedOut(done);
    });
  if (!chosen || !found) {
    return (
      <>
        <PageHead title={t('doctor.counter.title')} />
        <PatientSearch
          actionFor={(patient, born) => (
            <button
              className={button.main}
              type="button"
              disabled={busy}
              aria-label={t('doctor.counter.showOf', { name: patient.fullName, born })}
              onClick={() => load({ patient, born })}
            >
              {t('doctor.counter.show')}
            </button>
          )}
        />
      </>
    );
  }
  const { patient, born } = chosen;
  return (
    <>
      <div>
        <button className={styles.other} type="button" onClick={() => setChosen(null)}>
          <Icon name="back" />
          {t('doctor.counter.other')}
        </button>
        <PageHead
          lead={<NameStar name={patient.fullName} tone={toneOf(patient.id)} size={104} />}
          title={patient.fullName}
          about={
            <>
              {born}. <span className={styles.number}>{t('age.record', { mrn: patient.mrn })}</span>
            </>
          }
        />
      </div>
      <p className={styles.ask}>
        <Star icon="attention" tone="saffron" size={34} />
        {t('doctor.counter.ask')}
      </p>
      <p className={styles.done} role="status">
        {handedOut && t.rich('doctor.counter.done', { name: handedOut, drug: own })}
      </p>
      {!found.ok && <ProblemNote problem={found.problem} />}
      {found.ok && found.data.length === 0 && (
        <Card>
          <p>{t('doctor.counter.none')}</p>
        </Card>
      )}
      {found.ok && found.data.length > 0 && (
        <ul className={styles.list}>
          {found.data.map((one) => (
            // A new version is a new prescription to look at: its form starts over, with a new key
            <Ready key={`${one.id} ${one.version}`} prescription={one} zone={zone} onChange={(done) => load(chosen, done)} />
          ))}
        </ul>
      )}
    </>
  );
}

function Ready({
  prescription: {
    id,
    version,
    display,
    dosage,
    quantity,
    daysSupply,
    refillsLeft,
    timesDispensed,
    overrideReason,
    issuedAt,
    practitionerName,
  },
  zone,
  onChange,
}: Readonly<{ prescription: OpenPrescription; zone: string; onChange: (handedOut: string | null) => void }>) {
  const t = useTranslations();
  const times = clinicTimes(zone, useLocale());
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, start] = useTransition();
  const key = useRef<string | null>(null);
  const submit = () =>
    start(async () => {
      key.current ??= crypto.randomUUID();
      const refused = await handOut(id, version, key.current);
      setProblem(refused);
      if (!refused) {
        onChange(display);
      }
    });
  const date = times.day(issuedAt);
  // The first time is no refill
  const used = Math.max(timesDispensed - 1, 0);
  const left = t('refills.left', { count: refillsLeft });
  return (
    <li>
      <div className={styles.drug}>
        <Star icon="pill" tone={timesDispensed === 0 ? 'saffron' : 'emerald'} size={92} />
        <div className={styles.about}>
          <h2>
            <bdi>{display}</bdi>
          </h2>
          <p>
            {t.rich('doctor.counter.give', { quantity, days: daysSupply, b: (chunks) => <strong>{chunks}</strong> })}
            {'. '}
            <bdi>{dosage}</bdi>
          </p>
          <p className={styles.before}>
            {practitionerName
              ? t.rich('doctor.counter.from', { name: practitionerName, date, who: own })
              : t('doctor.counter.on', { date })}
            {'. '}
            {t('doctor.counter.times', { count: timesDispensed })}
          </p>
        </div>
        <div className={styles.give}>
          <span className={styles.refills}>
            {used + refillsLeft > 0 && (
              <span aria-hidden="true">
                <Refills used={used} left={refillsLeft} label={left} />
              </span>
            )}
            {left}
          </span>
          {problem?.status === 409 ? (
            <button className={button.quiet} type="button" onClick={() => onChange(null)}>
              {t('doctor.counter.again')}
            </button>
          ) : (
            <button
              className={`${button.main} ${button.big}`}
              type="button"
              disabled={busy}
              aria-label={t('doctor.counter.handOutOf', { drug: display })}
              onClick={submit}
            >
              <Icon name="check" />
              {t('doctor.counter.handOut')}
            </button>
          )}
        </div>
      </div>
      {overrideReason && (
        <p className={styles.warning}>
          <Star icon="alert" tone="red" size={44} />
          <span>{t('doctor.counter.inSpite', { reason: overrideReason })}</span>
        </p>
      )}
      {problem && <ProblemNote problem={problem} />}
    </li>
  );
}
