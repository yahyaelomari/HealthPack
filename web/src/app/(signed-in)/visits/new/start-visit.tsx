'use client';

import button from '@/components/button.module.css';
import fields from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { useKeptForm } from '@/components/use-kept-form';
import { VISIT_TYPES } from '@/lib/visit-words';
import { startVisit } from '../actions';

export function StartVisit({
  of,
  reason,
}: Readonly<{ of: { appointmentId: string } | { patientId: string }; reason: string | null }>) {
  const { problem, busy, onSubmit } = useKeptForm(startVisit.bind(null, of));
  return (
    <form className={fields.form} onSubmit={onSubmit}>
      <div className={fields.fields}>
        <label>
          Where
          <select name="type">
            {Object.entries(VISIT_TYPES).map(([type, words]) => (
              <option key={type} value={type}>
                {words}
              </option>
            ))}
          </select>
        </label>
        <label>
          Why
          <input name="reason" maxLength={500} defaultValue={reason ?? ''} />
        </label>
      </div>
      {problem && <ProblemNote problem={problem} />}
      <button className={button.main} type="submit" disabled={busy}>
        Start the visit
      </button>
    </form>
  );
}
