'use client';

import { useState } from 'react';
import { useTranslations } from 'use-intl';
import type { components } from '@/api/notification';
import button from '@/components/button.module.css';
import fields from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { useKeptForm } from '@/components/use-kept-form';
import { savePreferences } from './actions';
import styles from './messages.module.css';

type Preferences = components['schemas']['PreferenceResponse'];

/** "22:00:00" as a time field wants it */
const minutes = (time: string | null) => time?.slice(0, 5);

/** The form isn't emptied after saving, so what was chosen stays there to be seen. */
export function PreferencesForm({ preferences }: Readonly<{ preferences: Preferences }>) {
  const t = useTranslations('patient.messages');
  const common = useTranslations('common');
  const { problem, busy, round, onSubmit } = useKeptForm(async (form) => {
    const result = await savePreferences(null, form);
    return result.saved ? null : result.problem;
  });
  const [quiet, setQuiet] = useState(preferences.quietStart !== null);
  return (
    <form className={`${fields.form} ${styles.form}`} onSubmit={onSubmit}>
      <fieldset>
        <legend>{t('how')}</legend>
        <label className={fields.choice}>
          <input type="checkbox" name="email" defaultChecked={preferences.emailEnabled} />
          {t('email')}
        </label>
        <label className={fields.choice}>
          <input type="checkbox" name="sms" defaultChecked={preferences.smsEnabled} />
          {t('sms')}
        </label>
      </fieldset>
      <fieldset>
        <legend>{t('night')}</legend>
        <label className={fields.choice}>
          <input type="checkbox" name="quiet" checked={quiet} onChange={(event) => setQuiet(event.target.checked)} />
          {t('quiet')}
        </label>
        {quiet && (
          <div className={styles.hours}>
            <label className={fields.field}>
              {t('from')}
              <input type="time" name="quietStart" defaultValue={minutes(preferences.quietStart) ?? '22:00'} required />
            </label>
            <label className={fields.field}>
              {t('until')}
              <input type="time" name="quietEnd" defaultValue={minutes(preferences.quietEnd) ?? '07:00'} required />
            </label>
          </div>
        )}
      </fieldset>
      {/* Quiet hours are nights where the patient lives, which the service already knows. */}
      <input type="hidden" name="timeZone" value={preferences.timeZone} />
      <div className={fields.end}>
        <button className={button.main} type="submit" disabled={busy}>
          {common('save')}
        </button>
        <p role="status">{round > 0 && !problem && !busy && common('saved')}</p>
      </div>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
