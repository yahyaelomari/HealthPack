import Link from 'next/link';
import type { ReactNode } from 'react';
import type { Answer } from '@/lib/answer';
import { flagInWords, isCritical, normalRange } from '@/lib/lab-words';
import type { Happening, LabValue, PatientRecord } from '@/lib/record';
import { settings } from '@/lib/settings';
import { type ClinicTimes, clinicTimes } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import { inWords } from './happening-words';
import styles from './patient-record.module.css';
import { ProblemNote } from './problem-note';

/**
 * Everything about a patient on one page. The patient and the practitioner see the same: `valuesAt` is where one lab
 * value over time is, and `visitsAt` where a visit can be opened, for those who may.
 */
export function PatientRecordView({
  record,
  valuesAt,
  visitsAt,
}: Readonly<{ record: PatientRecord; valuesAt: string; visitsAt?: string }>) {
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <div className={styles.record}>
      <Part title="Lab values" answer={record.labValues} none="Nothing was measured yet." wide>
        {(values) => <LabValues values={values} valuesAt={valuesAt} times={times} />}
      </Part>
      <Part title="Drugs taken now" answer={record.prescriptions} none="None.">
        {(prescriptions) => (
          <ul>
            {prescriptions.map(({ id, display, dosage, supplyUntil, refillsLeft }) => (
              <li key={id}>
                <strong>{display}</strong>
                <span>{dosage}</span>
                <small>
                  {supplyUntil ? `Lasts until ${times.day(supplyUntil)}` : 'Not picked up yet'}
                  {`, ${refillsLeft === 0 ? 'no refills' : `${refillsLeft} ${refillsLeft === 1 ? 'refill' : 'refills'}`} left`}
                </small>
              </li>
            ))}
          </ul>
        )}
      </Part>
      <Part title="Coming up" answer={record.upcomingAppointments} none="No appointment.">
        {(appointments) => (
          <ul>
            {appointments.map(({ id, startsAt, reason, practitioner }) => (
              <li key={id}>
                <strong>
                  {times.day(startsAt)} at {times.time(startsAt)}
                </strong>
                {practitioner && <span>{practitioner.fullName}</span>}
                {reason && <small>{reason}</small>}
              </li>
            ))}
          </ul>
        )}
      </Part>
      <Part title="What happened lately" answer={record.timeline} none="Nothing yet." wide>
        {(happenings) => <Timeline happenings={happenings} visitsAt={visitsAt} times={times} />}
      </Part>
    </div>
  );
}

function Part<T>({
  title,
  answer,
  none,
  wide = false,
  children,
}: Readonly<{
  title: string;
  answer: Answer<T[]>;
  none: string;
  wide?: boolean;
  children: (all: T[]) => ReactNode;
}>) {
  return (
    <section className={wide ? `${styles.part} ${styles.wide}` : styles.part} aria-label={title}>
      <h2>{title}</h2>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && (answer.data.length === 0 ? <p>{none}</p> : children(answer.data))}
    </section>
  );
}

function LabValues({ values, valuesAt, times }: Readonly<{ values: LabValue[]; valuesAt: string; times: ClinicTimes }>) {
  return (
    <ul className={styles.values}>
      {values.map((value) => {
        const normal = normalRange(value);
        const outside = value.flag !== null && value.flag !== 'NORMAL';
        return (
          <li key={value.code} data-outside={outside} data-critical={isCritical(value.flag)}>
            <Link href={`${valuesAt}/${encodeURIComponent(value.code)}`}>{value.display}</Link>
            <span>
              <strong>{value.value}</strong> {unitInWords(value.unit)}
            </span>
            <span className={styles.meaning}>{flagInWords(value.flag)}</span>
            {normal && <small>Normal: {normal}</small>}
            <small>{times.day(value.measuredAt)}</small>
          </li>
        );
      })}
    </ul>
  );
}

function Timeline({
  happenings,
  visitsAt,
  times,
}: Readonly<{ happenings: Happening[]; visitsAt?: string | undefined; times: ClinicTimes }>) {
  return (
    <ol className={styles.timeline}>
      {happenings.map((one) => {
        const { title, detail } = inWords(one);
        return (
          <li key={`${one.kind} ${one.id}`}>
            <time dateTime={one.happenedAt}>
              {times.day(one.happenedAt)}, {times.time(one.happenedAt)}
            </time>
            <div>
              {visitsAt && one.kind === 'VISIT' ? (
                <Link href={`${visitsAt}/${one.encounterId}`}>{title}</Link>
              ) : (
                <strong>{title}</strong>
              )}
              {detail && <span>{detail}</span>}
            </div>
          </li>
        );
      })}
    </ol>
  );
}
