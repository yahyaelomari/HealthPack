'use client';

import Link from 'next/link';
import button from '@/components/button.module.css';
import { PatientSearch } from './patient-search';

export function AdminHome() {
  return (
    <>
      <PatientSearch
        actionFor={({ id, fullName, birthDate }) => (
          <>
            <Link
              className={button.quiet}
              href={`/patients/${id}`}
              aria-label={`Contact details of ${fullName}, born ${birthDate}`}
            >
              Details
            </Link>
            <Link
              className={button.quiet}
              href={`/audit?patient=${id}`}
              aria-label={`What happened to the records of ${fullName}, born ${birthDate}`}
            >
              What happened
            </Link>
          </>
        )}
      />
      <p>
        <Link href="/patients/new">Register a new patient</Link>
      </p>
    </>
  );
}
