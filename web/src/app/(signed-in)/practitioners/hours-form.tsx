'use client';

import { useState, useTransition } from 'react';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { useLoaded } from '@/components/use-loaded';
import type { Problem } from '@/lib/answer';
import { saveHours, type WorkingHours } from './actions';

const DAYS: [WorkingHours['day'], string][] = [
  ['MONDAY', 'Monday'],
  ['TUESDAY', 'Tuesday'],
  ['WEDNESDAY', 'Wednesday'],
  ['THURSDAY', 'Thursday'],
  ['FRIDAY', 'Friday'],
  ['SATURDAY', 'Saturday'],
  ['SUNDAY', 'Sunday'],
];

type Row = Required<WorkingHours> & { key: number };

/** The next one that is likely: the same hours on the following day. */
function after(last: Row | undefined): Row {
  if (!last) {
    return { key: 0, day: 'MONDAY', from: '09:00', to: '12:00', slotMinutes: 30 };
  }
  const index = DAYS.findIndex(([day]) => day === last.day);
  const [day] = DAYS[(index + 1) % DAYS.length] ?? ['MONDAY'];
  return { ...last, key: last.key + 1, day };
}

/** A week of working hours, which repeats. Patients can book the times that fit in. */
export function HoursForm({ id, hours }: Readonly<{ id: string; hours: WorkingHours[] }>) {
  const [rows, setRows] = useState<Row[]>(() =>
    hours.map(({ day, from, to, slotMinutes = 30 }, key) => ({
      key,
      day,
      from: from.slice(0, 5),
      to: to.slice(0, 5),
      slotMinutes,
    })),
  );
  const [result, setResult] = useState<{ problem: Problem | null } | null>(null);
  const [busy, start] = useTransition();
  const loaded = useLoaded();
  const update = (changed: Row[]) => {
    setRows(changed);
    setResult(null);
  };
  const set = (key: number, change: Partial<Row>) =>
    update(rows.map((row) => (row.key === key ? { ...row, ...change } : row)));
  const save = () =>
    start(async () => {
      const problem = await saveHours(
        id,
        rows.map(({ day, from, to, slotMinutes }) => ({ day, from, to, slotMinutes })),
      );
      setResult({ problem });
    });
  return (
    // Not an action: React would set every list back to its first choice after it
    <form
      className={styles.form}
      aria-labelledby="hours"
      onSubmit={(event) => {
        event.preventDefault();
        save();
      }}
    >
      <h2 id="hours">Working hours</h2>
      {rows.length === 0 && <p>None yet, so nobody can book an appointment.</p>}
      <ul className={styles.rows}>
        {rows.map((row) => (
          <li key={row.key} className={styles.row}>
            <div className={styles.fields}>
              <label>
                Day
                <select
                  value={row.day}
                  onChange={(event) => set(row.key, { day: event.target.value as WorkingHours['day'] })}
                >
                  {DAYS.map(([day, name]) => (
                    <option key={day} value={day}>
                      {name}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                From
                <input
                  type="time"
                  value={row.from}
                  onChange={(event) => set(row.key, { from: event.target.value })}
                  required
                />
              </label>
              <label>
                Until
                <input
                  type="time"
                  value={row.to}
                  onChange={(event) => set(row.key, { to: event.target.value })}
                  required
                />
              </label>
              <label>
                Minutes each
                <input
                  type="number"
                  min={5}
                  max={240}
                  value={row.slotMinutes}
                  onChange={(event) => set(row.key, { slotMinutes: Number(event.target.value) })}
                  required
                />
              </label>
            </div>
            <button
              className={button.quiet}
              type="button"
              aria-label={`Remove ${nameOf(row.day)}, ${row.from} until ${row.to}`}
              onClick={() => update(rows.filter(({ key }) => key !== row.key))}
            >
              Remove
            </button>
          </li>
        ))}
      </ul>
      <p>Appointments that are booked already stay as they are.</p>
      {result?.problem && <ProblemNote problem={result.problem} />}
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy || !loaded}>
          Save the week
        </button>
        <button
          className={button.quiet}
          type="button"
          onClick={() => {
            const next = after(rows.at(-1));
            update([...rows, { ...next, key: Math.max(-1, ...rows.map(({ key }) => key)) + 1 }]);
          }}
        >
          Add hours
        </button>
        <p role="status">{result?.problem === null && !busy && 'Saved'}</p>
      </div>
    </form>
  );
}

const nameOf = (wanted: WorkingHours['day']) => DAYS.find(([day]) => day === wanted)?.[1];
