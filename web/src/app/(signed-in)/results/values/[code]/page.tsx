import type { Metadata } from 'next';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { ValueCourse } from '@/components/value-course';
import { me } from '@/lib/me';

export const metadata: Metadata = { title: 'One value over time' };

export default async function ValueOverTime({ params }: PageProps<'/results/values/[code]'>) {
  const [who, { code }] = await Promise.all([me(), params]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, roles } = who.data;
  return patientId ? (
    <ValueCourse
      patientId={patientId}
      code={decodeURIComponent(code)}
      back={{ href: '/results', label: 'All your lab results' }}
    />
  ) : (
    <NotLinked roles={roles} />
  );
}
