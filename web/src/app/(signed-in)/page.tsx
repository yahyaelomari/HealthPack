import type { Metadata } from 'next';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { AdminHome } from './admin-home';
import { PatientHome } from './patient-home';
import { PharmacyCounter } from './pharmacy-counter';
import { PractitionerDay } from './practitioner-day';

export const metadata: Metadata = { title: 'Home' };

/** Each role starts with what it needs most: the next appointment, today's list, the counter of the pharmacy, or a patient. */
export default async function Home({ searchParams }: PageProps<'/'>) {
  const [who, { day }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, practitionerId, roles } = who.data;
  if (patientId) {
    return <PatientHome patientId={patientId} />;
  }
  if (practitionerId) {
    return <PractitionerDay practitionerId={practitionerId} day={day} />;
  }
  if (roles.includes('PHARMACIST')) {
    return <PharmacyCounter />;
  }
  return roles.includes('ADMIN') ? <AdminHome /> : <NotLinked roles={roles} />;
}
