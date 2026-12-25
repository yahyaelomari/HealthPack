'use client';

import Link from 'next/link';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { PatientSearch } from './patient-search';

export function AdminHome() {
  const t = useTranslations('office.patients');
  return (
    <PatientSearch
      actionFor={({ id, fullName: name }, born) => (
        <>
          <Link className={button.quiet} href={`/audit?patient=${id}`} aria-label={t('happenedFor', { name, born })}>
            {t('happened')}
          </Link>
          <Link className={button.quiet} href={`/patients/${id}`} aria-label={t('openFor', { name, born })}>
            {t('open')}
          </Link>
        </>
      )}
    />
  );
}
