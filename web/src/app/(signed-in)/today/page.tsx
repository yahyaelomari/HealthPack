import { notFound } from 'next/navigation';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { titled } from '@/lib/words';
import { PractitionerDay } from '../practitioner-day';

export const generateMetadata = () => titled('today');

/** The start of a practitioner: whom they see today, or on another day. */
export default async function Today({ searchParams }: PageProps<'/today'>) {
  const [who, { day }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { practitionerId } = who.data;
  return practitionerId ? <PractitionerDay practitionerId={practitionerId} day={day} /> : notFound();
}
