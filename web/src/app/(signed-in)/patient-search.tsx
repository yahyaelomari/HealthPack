'use client';

import { type ReactNode, useActionState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import type { PatientSummary } from '@/lib/practice';
import { searchPatients } from './patient-search-action';
import styles from './patient-search.module.css';

/**
 * The name is posted, so it never becomes part of a page's address, which the browser would remember.
 * `actionFor` adds what can be done with someone who was found.
 */
export function PatientSearch({ actionFor }: Readonly<{ actionFor?: (patient: PatientSummary) => ReactNode }>) {
  const [answer, search, busy] = useActionState(searchPatients, null);
  return (
    <>
      <h1>Find a patient</h1>
      <form className={styles.form} action={search}>
        <label htmlFor="lastName">Last name</label>
        <input id="lastName" name="lastName" type="search" autoComplete="off" maxLength={100} required />
        <button className={button.main} type="submit" disabled={busy}>
          Search
        </button>
      </form>
      <div aria-live="polite">
        {answer && !answer.ok && <ProblemNote problem={answer.problem} />}
        {answer?.ok && answer.data.patients.length === 0 && <p>Nobody with that last name.</p>}
        {answer?.ok && answer.data.patients.length > 0 && (
          <>
            <ul className={styles.found}>
              {answer.data.patients.map((patient) => (
                <li key={patient.id}>
                  <strong>{patient.fullName}</strong>
                  <span>
                    born {patient.birthDate}, record {patient.mrn}
                    {patient.status !== 'ACTIVE' && `, ${patient.status.toLowerCase()}`}
                  </span>
                  {actionFor?.(patient)}
                </li>
              ))}
            </ul>
            {answer.data.total > answer.data.patients.length && (
              <p>
                Showing {answer.data.patients.length} of {answer.data.total}. Type more of the name to see fewer.
              </p>
            )}
          </>
        )}
      </div>
    </>
  );
}
