import { PageHead } from '@/components/page-head';
import { titled, words } from '@/lib/words';
import { RecordSearch } from './record-search';

export const generateMetadata = () => titled('patients');

/** For practitioners. patient-service decides who may search. */
export default async function Records() {
  const t = await words('titles');
  return (
    <>
      <PageHead title={t('patients')} />
      <RecordSearch />
    </>
  );
}
