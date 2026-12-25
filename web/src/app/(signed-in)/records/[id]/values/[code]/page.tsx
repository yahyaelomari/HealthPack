import { ValueCourse } from '@/components/value-course';
import { titled, words } from '@/lib/words';

export const generateMetadata = () => titled('value');

/** lab-service decides who may see it. */
export default async function ValueOverTime({ params }: PageProps<'/records/[id]/values/[code]'>) {
  const [{ id, code }, t] = await Promise.all([params, words('doctor.record')]);
  return (
    <ValueCourse
      patientId={id}
      code={decodeURIComponent(code)}
      back={{ href: `/records/${id}`, label: t('back') }}
    />
  );
}
