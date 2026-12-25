import { PageHead } from '@/components/page-head';
import { titled, words } from '@/lib/words';
import { NewPractitionerForm } from '../practitioner-forms';

export const generateMetadata = () => titled('practitionerNew');

export default async function NewPractitioner() {
  const t = await words('titles');
  return (
    <>
      <PageHead title={t('practitionerNew')} back={{ href: '/practitioners', label: t('practitioners') }} />
      <NewPractitionerForm />
    </>
  );
}
