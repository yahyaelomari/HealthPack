import { PageHead } from '@/components/page-head';
import { titled, words } from '@/lib/words';
import { NewPatientForm } from '../patient-form';

export const generateMetadata = () => titled('patientNew');

export default async function NewPatient() {
  const t = await words('titles');
  return (
    <>
      <PageHead title={t('patientNew')} back={{ href: '/patients', label: t('patients') }} />
      <NewPatientForm />
    </>
  );
}
