'use client';

import Link from 'next/link';
import button from '@/components/button.module.css';
import { PatientSearch } from './patient-search';

export function AdminHome() {
  return (
    <PatientSearch
      actionFor={(patient) => (
        <Link
          className={button.quiet}
          href={`/audit?patient=${patient.id}`}
          aria-label={`What happened to the records of ${patient.fullName}, born ${patient.birthDate}`}
        >
          What happened
        </Link>
      )}
    />
  );
}
