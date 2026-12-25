import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { ValueCourse } from '@/components/value-course';
import { me } from '@/lib/me';
import { titled, words } from '@/lib/words';

export const generateMetadata = () => titled('value');

export default async function ValueOverTime({ params }: PageProps<'/results/values/[code]'>) {
  const [who, { code }, t] = await Promise.all([me(), params, words('patient.results')]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, roles } = who.data;
  return patientId ? (
    <ValueCourse
      patientId={patientId}
      code={decodeURIComponent(code)}
      back={{ href: '/results', label: t('all') }}
    />
  ) : (
    <NotLinked roles={roles} />
  );
}
