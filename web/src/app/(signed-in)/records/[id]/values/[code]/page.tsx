import type { Metadata } from 'next';
import { ValueCourse } from '@/components/value-course';

export const metadata: Metadata = { title: 'One value over time' };

/** lab-service decides who may see it. */
export default async function ValueOverTime({ params }: PageProps<'/records/[id]/values/[code]'>) {
  const { id, code } = await params;
  return (
    <ValueCourse
      patientId={id}
      code={decodeURIComponent(code)}
      back={{ href: `/records/${id}`, label: 'Back to the record' }}
    />
  );
}
