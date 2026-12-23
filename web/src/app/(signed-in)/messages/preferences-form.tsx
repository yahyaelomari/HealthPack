'use client';

import { useActionState, useState } from 'react';
import type { components } from '@/api/notification';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { savePreferences } from './actions';
import styles from './messages.module.css';

type Preferences = components['schemas']['PreferenceResponse'];

/** "22:00:00" as a time field wants it */
const minutes = (time: string | null) => time?.slice(0, 5);

export function PreferencesForm({ preferences }: Readonly<{ preferences: Preferences }>) {
  const [result, save, busy] = useActionState(savePreferences, null);
  const [quiet, setQuiet] = useState(preferences.quietStart !== null);
  return (
    <form className={styles.form} action={save}>
      <fieldset>
        <legend>How should we reach you?</legend>
        <label>
          <input type="checkbox" name="email" defaultChecked={preferences.emailEnabled} />
          By email
        </label>
        <label>
          <input type="checkbox" name="sms" defaultChecked={preferences.smsEnabled} />
          By text message
        </label>
      </fieldset>
      <fieldset>
        <legend>Not at night?</legend>
        <label>
          <input type="checkbox" name="quiet" checked={quiet} onChange={(event) => setQuiet(event.target.checked)} />
          Keep messages back during quiet hours
        </label>
        {quiet && (
          <div className={styles.hours}>
            <label>
              From
              <input type="time" name="quietStart" defaultValue={minutes(preferences.quietStart) ?? '22:00'} required />
            </label>
            <label>
              until
              <input type="time" name="quietEnd" defaultValue={minutes(preferences.quietEnd) ?? '07:00'} required />
            </label>
          </div>
        )}
      </fieldset>
      {/* Quiet hours are nights where the patient lives, which the service already knows. */}
      <input type="hidden" name="timeZone" value={preferences.timeZone} />
      <div className={styles.save}>
        <button className={button.main} type="submit" disabled={busy}>
          Save
        </button>
        <p role="status">{result?.saved && !busy && 'Saved'}</p>
      </div>
      {result && !result.saved && <ProblemNote problem={result.problem} />}
    </form>
  );
}
