'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import type { components } from '@/api/scheduling';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { Icon } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import { register, saveContact } from './actions';

type Schemas = components['schemas'];

const SPECIALTIES: Schemas['PractitionerResponse']['specialty'][] = [
  'GENERAL_PRACTICE',
  'CARDIOLOGY',
  'DERMATOLOGY',
  'PEDIATRICS',
  'PSYCHIATRY',
];

export function NewPractitionerForm() {
  const t = useTranslations();
  const [sent, send, busy] = useActionState(register, null);
  const values = sent?.values ?? {};
  return (
    <form className={styles.form} action={send}>
      <div className={styles.fields}>
        <label>
          {t('office.practitioner.name')}
          <input name="fullName" defaultValue={values.fullName} maxLength={200} autoComplete="off" dir="auto" required />
          <small>{t('office.practitioner.nameHint')}</small>
        </label>
        <label>
          {t('office.practitioner.specialty')}
          <select key={values.specialty} name="specialty" defaultValue={values.specialty}>
            {SPECIALTIES.map((value) => (
              <option key={value} value={value}>
                {t(`specialty.${value}`)}
              </option>
            ))}
          </select>
        </label>
        <label>
          {t('office.practitioner.npi')}
          <input name="npi" defaultValue={values.npi} maxLength={20} autoComplete="off" dir="ltr" required />
          <small>{t('office.practitioner.npiHint')}</small>
        </label>
      </div>
      {sent?.problem && <ProblemNote problem={sent.problem} />}
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          <Icon name="check" />
          {t('office.form.register')}
        </button>
      </div>
    </form>
  );
}

export function ContactForm({
  id,
  contact,
}: Readonly<{ id: string; contact: Schemas['PractitionerContactResponse'] }>) {
  const t = useTranslations();
  const [sent, send, busy] = useActionState(saveContact.bind(null, id), null);
  return (
    <form className={styles.form} action={send} aria-labelledby="contact">
      <h2 id="contact">{t('office.contact.title')}</h2>
      <p>{t('office.contact.about')}</p>
      <div className={styles.fields}>
        <label>
          {t('office.form.email')}
          <input
            name="email"
            type="email"
            defaultValue={sent?.values.email ?? contact.email ?? ''}
            maxLength={254}
            autoComplete="off"
            dir="ltr"
            required
          />
        </label>
        <label>
          {t('office.form.phone')}
          <input
            name="phone"
            type="tel"
            defaultValue={sent?.values.phone ?? contact.phone ?? ''}
            pattern="\+[1-9][0-9 \(\)\.\-]{6,30}"
            title={t('office.contact.phoneHint')}
            autoComplete="off"
            dir="ltr"
          />
          <small>{t('office.contact.phoneHint')}</small>
        </label>
      </div>
      {sent?.problem && <ProblemNote problem={sent.problem} />}
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy}>
          {t('common.save')}
        </button>
        <p role="status">{sent?.saved && !busy && t('common.saved')}</p>
      </div>
    </form>
  );
}
