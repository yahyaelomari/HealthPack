import type { Metadata } from 'next';
import Link from 'next/link';
import button from '@/components/button.module.css';
import { LiveRecord } from '@/components/live-record';
import { PatientRecordView } from '@/components/patient-record';
import { ProblemNote } from '@/components/problem-note';
import { recordOf } from '@/lib/record';
import { settings } from '@/lib/settings';
import { ageOn, clinicTimes, dateOnly } from '@/lib/times';
import styles from './page.module.css';
import { RecordDeath } from './record-death';

export const metadata: Metadata = { title: 'Record' };

/** What a practitioner reads before and during a visit. */
export default async function Record({ params }: PageProps<'/records/[id]'>) {
  const { id } = await params;
  const answer = await recordOf(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { firstName, lastName, mrn, birthDate, deceasedOn, closed } = answer.data;
  const today = clinicTimes(settings().clinicTimeZone).isoDay(new Date());
  return (
    <>
      <div>
        <h1>
          {firstName} {lastName}
        </h1>
        <p>
          {birthDate && `Born ${dateOnly(birthDate)}${deceasedOn ? '' : `, ${ageOn(today, birthDate)}`}. `}
          {mrn && `Record ${mrn}`}
        </p>
      </div>
      {closed ? (
        <p className={styles.closed}>
          {deceasedOn
            ? `Died on ${dateOnly(deceasedOn)}${birthDate ? `, ${ageOn(deceasedOn, birthDate)}` : ''}.`
            : 'This record is closed.'}{' '}
          Nothing new can be recorded.
        </p>
      ) : (
        <p>
          <Link className={button.main} href={`/visits/new?patient=${id}`}>
            Start a visit
          </Link>
        </p>
      )}
      <LiveRecord patientId={id} />
      <PatientRecordView record={answer.data} valuesAt={`/records/${id}/values`} visitsAt="/visits" />
      {!deceasedOn && <RecordDeath id={id} name={`${firstName} ${lastName}`} today={today} />}
    </>
  );
}
