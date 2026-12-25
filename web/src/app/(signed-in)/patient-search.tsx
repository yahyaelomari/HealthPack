'use client';

import { type ReactNode, useActionState } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { Icon } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import type { PatientSummary } from '@/lib/practice';
import { ageOn, clinicTimes } from '@/lib/times';
import { searchPatients } from './patient-search-action';
import styles from './patient-search.module.css';

/** Tells two patients with the same name apart: "Born 3 Feb 1980, 46 years old" */
type Born = string;

/**
 * The name is posted, so it never becomes part of a page's address, which the browser would remember.
 * `actionFor` adds what can be done with someone who was found. The page around it has the heading.
 */
export function PatientSearch({
  actionFor,
}: Readonly<{ actionFor?: (patient: PatientSummary, born: Born) => ReactNode }>) {
  const t = useTranslations();
  const times = clinicTimes('UTC', useLocale());
  const [answer, search, busy] = useActionState(searchPatients, null);
  const bornOf = ({ birthDate }: PatientSummary, today: string) =>
    t('age.bornAndAge', {
      date: times.dateOnly(birthDate),
      age: t('age.years', { years: ageOn(today, birthDate) }),
    });
  return (
    <>
      <Card>
        <form className={styles.form} action={search} role="search">
          <label htmlFor="lastName">{t('search.lastName')}</label>
          <input
            id="lastName"
            name="lastName"
            type="search"
            defaultValue={answer?.asked}
            autoComplete="off"
            maxLength={100}
            dir="auto"
            required
          />
          <button className={button.main} type="submit" disabled={busy}>
            <Icon name="search" />
            {t('common.search')}
          </button>
        </form>
      </Card>
      <div className={styles.answer} aria-live="polite">
        {answer && !answer.ok && <ProblemNote problem={answer.problem} />}
        {answer?.ok && answer.data.patients.length === 0 && <p>{t('search.nobody')}</p>}
        {answer?.ok && answer.data.patients.length > 0 && (
          <Card tight>
            <Items>
              {answer.data.patients.map((patient) => (
                <Item
                  key={patient.id}
                  lead={<NameStar name={patient.fullName} tone={toneOf(patient.id)} />}
                  title={patient.fullName}
                  about={
                    <>
                      {bornOf(patient, answer.data.today)}. <span className={styles.number}>{t('age.record', { mrn: patient.mrn })}</span>
                      {patient.status !== 'ACTIVE' && `. ${t(`patientStatus.${patient.status}`)}`}
                    </>
                  }
                >
                  {actionFor?.(patient, bornOf(patient, answer.data.today))}
                </Item>
              ))}
            </Items>
          </Card>
        )}
        {answer?.ok && answer.data.total > answer.data.patients.length && (
          <p>{t('search.some', { shown: answer.data.patients.length, total: answer.data.total })}</p>
        )}
      </div>
    </>
  );
}
