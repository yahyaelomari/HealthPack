'use client';

import { useState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import fields from '@/components/fields.module.css';
import type { IconName } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import { Star } from '@/components/star';
import { useKeptForm } from '@/components/use-kept-form';
import type { VisitType } from '@/lib/visits';
import { startVisit } from '../actions';
import styles from './start-visit.module.css';

const TYPES: [VisitType, IconName][] = [
  ['AMBULATORY', 'stethoscope'],
  ['VIRTUAL', 'video'],
  ['EMERGENCY', 'attention'],
  ['INPATIENT', 'home'],
];

export function StartVisit({
  of,
  reason,
}: Readonly<{ of: { appointmentId: string } | { patientId: string }; reason: string | null }>) {
  const t = useTranslations();
  const [chosen, setChosen] = useState<VisitType>('AMBULATORY');
  const { problem, busy, onSubmit } = useKeptForm(startVisit.bind(null, of));
  return (
    <form className={fields.form} onSubmit={onSubmit}>
      <fieldset>
        <legend>{t('doctor.start.where')}</legend>
        <div className={styles.types}>
          {TYPES.map(([type, icon]) => (
            <label key={type} className={styles.type}>
              <Star icon={icon} tone={type === chosen ? 'emerald' : 'pale'} size={56} />
              <input type="radio" name="type" value={type} checked={type === chosen} onChange={() => setChosen(type)} />
              {t(`visitType.${type}`)}
            </label>
          ))}
        </div>
      </fieldset>
      <div className={styles.why}>
        <label className={fields.field}>
          {t('doctor.start.why')}
          <input name="reason" maxLength={500} defaultValue={reason ?? ''} dir="auto" />
        </label>
        <button className={`${button.main} ${button.big}`} type="submit" disabled={busy}>
          {t('doctor.start.submit')}
        </button>
      </div>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
