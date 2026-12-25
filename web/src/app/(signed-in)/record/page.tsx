import { LiveRecord } from '@/components/live-record';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { PatientRecordView } from '@/components/patient-record';
import { ProblemNote } from '@/components/problem-note';
import { RecordTabs } from '@/components/tabs';
import { me } from '@/lib/me';
import { recordOf } from '@/lib/record';
import { titled, words } from '@/lib/words';

export const generateMetadata = () => titled('record');

/** What the clinic knows about the patient, all on one page. */
export default async function Record() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, roles } = who.data;
  if (!patientId) {
    return <NotLinked roles={roles} />;
  }
  const [record, t] = await Promise.all([recordOf(patientId), words('patient.record')]);
  if (!record.ok) {
    return <ProblemNote problem={record.problem} />;
  }
  const { mrn } = record.data;
  return (
    <>
      <PageHead title={t('title')} about={mrn && t('number', { mrn })} />
      <RecordTabs current="/record" />
      <LiveRecord patientId={patientId} />
      <PatientRecordView record={record.data} valuesAt="/results/values" />
    </>
  );
}
