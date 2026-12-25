import Link from 'next/link';
import button from '@/components/button.module.css';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { allWords, titled } from '@/lib/words';
import { AdminHome } from '../admin-home';

export const generateMetadata = () => titled('patients');

/** The start of an administrator. */
export default async function Patients() {
  const t = await allWords();
  return (
    <>
      <PageHead title={t('titles.patients')}>
        <Link className={button.main} href="/patients/new">
          <Icon name="plus" />
          {t('office.patients.new')}
        </Link>
      </PageHead>
      <AdminHome />
    </>
  );
}
