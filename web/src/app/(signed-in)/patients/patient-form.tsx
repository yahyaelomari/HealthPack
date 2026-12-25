'use client';

import Link from 'next/link';
import { useActionState } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { Icon } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, Star, toneOf } from '@/components/star';
import { EMPTY, type PatientValues } from '@/lib/patient-form';
import type { PatientSummary } from '@/lib/practice';
import { clinicTimes } from '@/lib/times';
import { change, register, type Sent } from './actions';
import own from './patient-form.module.css';

export function NewPatientForm() {
  const t = useTranslations('office.form');
  const [sent, send, busy] = useActionState(register, null);
  const alike = sent?.alike;
  return (
    <form className={styles.form} action={send}>
      <PatientFields values={sent?.values ?? EMPTY} />
      {alike && <Alike people={alike} />}
      <Outcome sent={sent} />
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          <Icon name="check" />
          {t(alike ? 'registerOther' : 'register')}
        </button>
      </div>
    </form>
  );
}

/** People who may be the one that is being registered. */
function Alike({ people }: Readonly<{ people: PatientSummary[] }>) {
  const t = useTranslations();
  const { dateOnly } = clinicTimes('UTC', useLocale());
  return (
    <div className={styles.alike} role="alert">
      <div className={own.question}>
        <Star icon="question" tone="saffron" size={64} />
        <div>
          <h2>{t('office.form.alike.title')}</h2>
          <p>{t('office.form.alike.why')}</p>
        </div>
      </div>
      <Items>
        {people.map(({ id, fullName, mrn, birthDate }) => (
          <Item
            key={id}
            lead={<NameStar name={fullName} tone={toneOf(id)} size={52} />}
            title={fullName}
            about={`${t('age.born', { date: dateOnly(birthDate) })}. ${t('age.record', { mrn })}`}
          >
            <Link
              className={button.quiet}
              href={`/patients/${id}`}
              aria-label={t('office.form.alike.openFor', { name: fullName, mrn })}
            >
              {t('office.form.alike.open')}
            </Link>
          </Item>
        ))}
      </Items>
    </div>
  );
}

export function PatientDetailsForm({
  id,
  version,
  values,
}: Readonly<{ id: string; version: number; values: PatientValues }>) {
  const t = useTranslations('common');
  const [sent, send, busy] = useActionState(change.bind(null, id, version), null);
  return (
    <form className={styles.form} action={send}>
      <PatientFields values={sent?.values ?? values} />
      <Outcome sent={sent} />
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          {t('save')}
        </button>
        <p role="status">{sent?.saved && !busy && t('saved')}</p>
      </div>
    </form>
  );
}

function Outcome({ sent }: Readonly<{ sent: Sent | null }>) {
  return sent?.problem ? <ProblemNote problem={sent.problem} /> : null;
}

function PatientFields({ values }: Readonly<{ values: PatientValues }>) {
  const t = useTranslations('office.form');
  const gender = useTranslations('gender');
  return (
    <>
      <fieldset>
        <legend>{t('who')}</legend>
        <div className={styles.fields}>
          <label>
            {t('firstName')}
            <input
              name="firstName"
              defaultValue={values.firstName}
              maxLength={100}
              autoComplete="off"
              dir="auto"
              required
            />
          </label>
          <label>
            {t('lastName')}
            <input name="lastName" defaultValue={values.lastName} maxLength={100} autoComplete="off" dir="auto" required />
          </label>
          <label>
            {t('birthDate')}
            <input name="birthDate" type="date" defaultValue={values.birthDate} required />
          </label>
          <label>
            {t('gender')}
            {/* The key makes React take a new default value after the form was sent */}
            <select key={values.gender} name="gender" defaultValue={values.gender}>
              <option value="UNKNOWN">{gender('UNKNOWN')}</option>
              <option value="FEMALE">{gender('FEMALE')}</option>
              <option value="MALE">{gender('MALE')}</option>
              <option value="OTHER">{gender('OTHER')}</option>
            </select>
          </label>
        </div>
      </fieldset>
      <fieldset>
        <legend>{t('reach')}</legend>
        <div className={styles.fields}>
          <label>
            {t('email')}
            <input name="email" type="email" defaultValue={values.email} maxLength={255} autoComplete="off" dir="ltr" />
          </label>
          <label>
            {t('phone')}
            <input
              name="phone"
              type="tel"
              defaultValue={values.phone}
              pattern="\+?[0-9][0-9 \(\)\.\/\-]{5,31}"
              title={t('phoneHint')}
              autoComplete="off"
              dir="ltr"
            />
          </label>
          <label>
            {t('line1')}
            <input name="line1" defaultValue={values.line1} maxLength={200} autoComplete="off" dir="auto" />
          </label>
          <label>
            {t('line2')}
            <input name="line2" defaultValue={values.line2} maxLength={200} autoComplete="off" dir="auto" />
          </label>
          <label>
            {t('city')}
            <input name="city" defaultValue={values.city} maxLength={100} autoComplete="off" dir="auto" />
          </label>
          <label>
            {t('postalCode')}
            <input name="postalCode" defaultValue={values.postalCode} maxLength={20} autoComplete="off" dir="ltr" />
          </label>
          <label>
            {t('country')}
            <input
              name="countryCode"
              defaultValue={values.countryCode}
              maxLength={2}
              pattern="[A-Za-z]{2}"
              title={t('countryHint')}
              autoComplete="off"
              dir="ltr"
            />
            <small>{t('countryHint')}</small>
          </label>
        </div>
      </fieldset>
    </>
  );
}
