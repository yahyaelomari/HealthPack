'use client';

import { useActionState } from 'react';
import type { components } from '@/api/scheduling';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { register, saveContact } from './actions';

type Schemas = components['schemas'];

export function NewPractitionerForm({
  specialties,
}: Readonly<{ specialties: { value: Schemas['PractitionerResponse']['specialty']; name: string }[] }>) {
  const [sent, send, busy] = useActionState(register, null);
  const values = sent?.values ?? {};
  return (
    <form className={styles.form} action={send}>
      <div className={styles.fields}>
        <label>
          Name
          <input name="fullName" defaultValue={values.fullName} maxLength={200} autoComplete="off" required />
          <small>As patients should read it, such as Dr Lena Moreau</small>
        </label>
        <label>
          Specialty
          <select key={values.specialty} name="specialty" defaultValue={values.specialty}>
            {specialties.map(({ value, name }) => (
              <option key={value} value={value}>
                {name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Registration number
          <input name="npi" defaultValue={values.npi} maxLength={20} autoComplete="off" required />
          <small>The NPI, or the number of the medical council</small>
        </label>
      </div>
      {sent?.problem && <ProblemNote problem={sent.problem} />}
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          Register
        </button>
      </div>
    </form>
  );
}

export function ContactForm({
  id,
  contact,
}: Readonly<{ id: string; contact: Schemas['PractitionerContactResponse'] }>) {
  const [sent, send, busy] = useActionState(saveContact.bind(null, id), null);
  return (
    <form className={styles.form} action={send} aria-labelledby="contact">
      <h2 id="contact">Where messages go</h2>
      <p>A dangerous lab value is sent here at any hour. Patients never see this.</p>
      <div className={styles.fields}>
        <label>
          Email
          <input
            name="email"
            type="email"
            defaultValue={sent?.values.email ?? contact.email ?? ''}
            maxLength={254}
            autoComplete="off"
            required
          />
        </label>
        <label>
          Phone
          <input
            name="phone"
            type="tel"
            defaultValue={sent?.values.phone ?? contact.phone ?? ''}
            pattern="\+[1-9][0-9 \(\)\.\-]{6,30}"
            title="With the country, such as +212 600 000000"
            autoComplete="off"
          />
          <small>With the country, such as +212 600 000000</small>
        </label>
      </div>
      {sent?.problem && <ProblemNote problem={sent.problem} />}
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          Save
        </button>
        <p role="status">{sent?.saved && !busy && 'Saved'}</p>
      </div>
    </form>
  );
}
