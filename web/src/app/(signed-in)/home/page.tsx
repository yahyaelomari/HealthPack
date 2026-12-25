import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { titled } from '@/lib/words';
import { PatientHome } from '../patient-home';

export const generateMetadata = () => titled('home');

/** The start of a patient: the next appointment. */
export default async function Home() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, roles } = who.data;
  return patientId ? <PatientHome patientId={patientId} /> : <NotLinked roles={roles} />;
}
