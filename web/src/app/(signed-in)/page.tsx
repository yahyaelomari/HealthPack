import { redirect } from 'next/navigation';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { type Me, me } from '@/lib/me';

/** Leads everybody to what they need most. Whoever works here and is a patient too begins with the work. */
export default async function Start() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const first = firstPageOf(who.data);
  return first ? redirect(first) : <NotLinked roles={who.data.roles} />;
}

function firstPageOf({ patientId, practitionerId, roles }: Me): string | null {
  if (practitionerId) {
    return '/today';
  }
  if (roles.includes('PHARMACIST')) {
    return '/counter';
  }
  if (roles.includes('ADMIN')) {
    return '/patients';
  }
  return patientId && '/home';
}
