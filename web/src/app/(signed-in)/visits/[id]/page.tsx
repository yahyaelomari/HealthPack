import type { Metadata } from 'next';
import Link from 'next/link';
import type { ReactNode } from 'react';
import { ProblemNote } from '@/components/problem-note';
import type { Answer } from '@/lib/answer';
import { statusInWords } from '@/lib/lab-words';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import { CONDITION_STATUS, PRIORITIES, VISIT_STATUS, VISIT_TYPES } from '@/lib/visit-words';
import { visitRecord } from '@/lib/visits';
import { cancelPrescription, cancelTest, cancelVisit } from '../actions';
import { Diagnose, Finish, Measure, OrderTest, Resolve, WithReason } from './forms';
import { Prescribe } from './prescribe';
import styles from './visit.module.css';

export const metadata: Metadata = { title: 'Visit' };

/** Where a practitioner writes down a visit while it goes on. Afterwards it can only be read. */
export default async function Visit({ params }: PageProps<'/visits/[id]'>) {
  const { id } = await params;
  const answer = await visitRecord(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { encounter, patientName, observations, conditions, labOrders, prescriptions } = answer.data;
  const { type, status, startedAt, reason, cancelReason } = encounter;
  const isOpen = status === 'IN_PROGRESS';
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>{patientName ?? 'A patient whose name can’t be shown right now'}</h1>
      <div>
        <p>
          {VISIT_TYPES[type]}, {times.day(startedAt)} at {times.time(startedAt)}. {VISIT_STATUS[status]}.
        </p>
        {reason && <p>Reason: {reason}</p>}
        {cancelReason && <p>Cancelled because: {cancelReason}</p>}
        <p>
          <Link href={`/records/${encounter.patientId}`}>Open the record</Link>
        </p>
      </div>
      <Part title="Measurements" answer={observations} none="Nothing measured." form={isOpen && <Measure id={id} />}>
        {(one) => (
          <li key={one.id}>
            <span>{one.display}</span>
            <strong>
              {one.value} {unitInWords(one.unit)}
            </strong>
          </li>
        )}
      </Part>
      <Part title="Diagnoses" answer={conditions} none="No diagnosis." form={isOpen && <Diagnose id={id} />}>
        {(one) => (
          <li key={one.id}>
            <span>
              {one.display}
              {one.onsetDate && <small>since {dateOnly(one.onsetDate)}</small>}
            </span>
            <span>{CONDITION_STATUS[one.clinicalStatus]}</span>
            {one.clinicalStatus !== 'RESOLVED' && <Resolve id={one.id} about={one.display} />}
          </li>
        )}
      </Part>
      <Part title="Lab tests" answer={labOrders} none="No test ordered." form={isOpen && <OrderTest id={id} />}>
        {(one) => (
          <li key={one.id}>
            <span>
              {one.display}
              <small>
                {PRIORITIES[one.priority]}
                {one.cancelReason && `. ${one.cancelReason}`}
              </small>
            </span>
            <span>{statusInWords(one.status)}</span>
            {one.status === 'ORDERED' && (
              <WithReason
                action={cancelTest.bind(null, one.id)}
                open="Cancel"
                about={one.display}
                question="Why is the test not needed?"
                submit="Cancel the test"
              />
            )}
          </li>
        )}
      </Part>
      <Part
        title="Prescriptions"
        answer={prescriptions}
        none="Nothing prescribed."
        form={isOpen && <Prescribe id={id} />}
      >
        {(one) => (
          <li key={one.id}>
            <span>
              {one.display}
              <small>
                {one.dosage}. {one.quantity} for {one.daysSupply} {one.daysSupply === 1 ? 'day' : 'days'},{' '}
                {one.refills === 0 ? 'no refills' : `${one.refills} ${one.refills === 1 ? 'refill' : 'refills'}`}
                {one.overrideReason && `. Prescribed in spite of another drug: ${one.overrideReason}`}
                {one.cancelReason && `. Cancelled: ${one.cancelReason}`}
              </small>
            </span>
            {one.status === 'ACTIVE' && (
              <WithReason
                action={cancelPrescription.bind(null, one.id)}
                open="Cancel"
                about={one.display}
                question="Why should the patient stop? They can read this."
                submit="Cancel the prescription"
              />
            )}
          </li>
        )}
      </Part>
      {isOpen && (
        <div className={styles.end}>
          <Finish id={id} />
          <WithReason
            action={cancelVisit.bind(null, id)}
            open="This visit didn’t happen"
            about="this visit"
            question="What happened instead?"
            submit="Cancel the visit"
          />
        </div>
      )}
    </>
  );
}

function Part<T>({
  title,
  answer,
  none,
  form,
  children,
}: Readonly<{
  title: string;
  answer: Answer<T[]>;
  none: string;
  form: ReactNode;
  children: (one: T) => ReactNode;
}>) {
  return (
    <section className={styles.part} aria-label={title}>
      <h2>{title}</h2>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.length === 0 && !form && <p>{none}</p>}
      {answer.ok && answer.data.length > 0 && <ul>{answer.data.map(children)}</ul>}
      {form}
    </section>
  );
}
