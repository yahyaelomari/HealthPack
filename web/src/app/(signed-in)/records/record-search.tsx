'use client';

import Link from 'next/link';
import button from '@/components/button.module.css';
import { PatientSearch } from '../patient-search';

export function RecordSearch() {
  return (
    <PatientSearch
      actionFor={({ id, fullName, birthDate }) => (
        <Link className={button.quiet} href={`/records/${id}`} aria-label={`Record of ${fullName}, born ${birthDate}`}>
          Open the record
        </Link>
      )}
    />
  );
}
