'use client';

import Link from 'next/link';
import { useActionState } from 'react';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { EMPTY, type PatientValues } from '@/lib/patient-form';
import { change, register, type Sent } from './actions';

export function NewPatientForm() {
  const [sent, send, busy] = useActionState(register, null);
  const alike = sent?.alike;
  return (
    <form className={styles.form} action={send}>
      <PatientFields values={sent?.values ?? EMPTY} />
      {alike && (
        <div className={styles.alike} role="alert">
          <strong>Is it one of these people? They have the same last name and birth date.</strong>
          <ul>
            {alike.map(({ id, fullName, mrn }) => (
              <li key={id}>
                <Link href={`/patients/${id}`}>{fullName}</Link>, record {mrn}
              </li>
            ))}
          </ul>
        </div>
      )}
      <Outcome sent={sent} />
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          {alike ? 'No, it is someone else: register' : 'Register'}
        </button>
      </div>
    </form>
  );
}

export function PatientDetailsForm({
  id,
  version,
  values,
}: Readonly<{ id: string; version: number; values: PatientValues }>) {
  const [sent, send, busy] = useActionState(change.bind(null, id, version), null);
  return (
    <form className={styles.form} action={send}>
      <PatientFields values={sent?.values ?? values} />
      <Outcome sent={sent} />
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          Save
        </button>
        <p role="status">{sent?.saved && !busy && 'Saved'}</p>
      </div>
    </form>
  );
}

function Outcome({ sent }: Readonly<{ sent: Sent | null }>) {
  return sent?.problem ? <ProblemNote problem={sent.problem} /> : null;
}

function PatientFields({ values }: Readonly<{ values: PatientValues }>) {
  return (
    <>
      <div className={styles.fields}>
        <label>
          First name
          <input name="firstName" defaultValue={values.firstName} maxLength={100} autoComplete="off" required />
        </label>
        <label>
          Last name
          <input name="lastName" defaultValue={values.lastName} maxLength={100} autoComplete="off" required />
        </label>
        <label>
          Birth date
          <input name="birthDate" type="date" defaultValue={values.birthDate} required />
        </label>
        <label>
          Gender
          {/* The key makes React take a new default value after the form was sent */}
          <select key={values.gender} name="gender" defaultValue={values.gender}>
            <option value="UNKNOWN">Not known</option>
            <option value="FEMALE">Female</option>
            <option value="MALE">Male</option>
            <option value="OTHER">Other</option>
          </select>
        </label>
      </div>
      <fieldset>
        <legend>How to reach them</legend>
        <div className={styles.fields}>
          <label>
            Email
            <input name="email" type="email" defaultValue={values.email} maxLength={255} autoComplete="off" />
          </label>
          <label>
            Phone
            <input
              name="phone"
              type="tel"
              defaultValue={values.phone}
              pattern="\+?[0-9][0-9 \(\)\.\/\-]{5,31}"
              title="Digits, and spaces or + ( ) . / - between them"
              autoComplete="off"
            />
          </label>
          <label>
            Address
            <input name="line1" defaultValue={values.line1} maxLength={200} autoComplete="off" />
          </label>
          <label>
            Address, second line
            <input name="line2" defaultValue={values.line2} maxLength={200} autoComplete="off" />
          </label>
          <label>
            City
            <input name="city" defaultValue={values.city} maxLength={100} autoComplete="off" />
          </label>
          <label>
            Postal code
            <input name="postalCode" defaultValue={values.postalCode} maxLength={20} autoComplete="off" />
          </label>
          <label>
            Country
            <input
              name="countryCode"
              defaultValue={values.countryCode}
              maxLength={2}
              pattern="[A-Za-z]{2}"
              title="Two letters, such as MA or FR"
              autoComplete="off"
            />
            <small>Two letters, such as MA or FR</small>
          </label>
        </div>
      </fieldset>
    </>
  );
}
