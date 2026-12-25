'use client';

import Link from 'next/link';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { PatientSearch } from '../patient-search';

export function RecordSearch() {
  const t = useTranslations('doctor.find');
  return (
    <PatientSearch
      actionFor={({ id, fullName }, born) => (
        <Link className={button.main} href={`/records/${id}`} aria-label={t('openOf', { name: fullName, born })}>
          {t('open')}
        </Link>
      )}
    />
  );
}
