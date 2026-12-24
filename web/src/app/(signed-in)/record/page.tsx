import type { Metadata } from 'next';
import { LiveRecord } from '@/components/live-record';
import { NotLinked } from '@/components/not-linked';
import { PatientRecordView } from '@/components/patient-record';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { recordOf } from '@/lib/record';

export const metadata: Metadata = { title: 'Your record' };

/** The patient's own record: the same that their practitioner sees. */
export default async function OwnRecord() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, roles } = who.data;
  if (!patientId) {
    return <NotLinked roles={roles} />;
  }
  const answer = await recordOf(patientId);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  return (
    <>
      <div>
        <h1>Your record</h1>
        {answer.data.mrn && <p>Number {answer.data.mrn}</p>}
      </div>
      <LiveRecord patientId={patientId} />
      <PatientRecordView record={answer.data} valuesAt="/results/values" />
    </>
  );
}
