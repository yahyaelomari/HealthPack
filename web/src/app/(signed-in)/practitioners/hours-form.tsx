'use client';

import { useState, useTransition } from 'react';
import { flushSync } from 'react-dom';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { Icon } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import { useLoaded } from '@/components/use-loaded';
import type { Problem } from '@/lib/answer';
import { saveHours, type WorkingHours } from './actions';
import own from './hours-form.module.css';
import { DAYS, isComplete, type Period, SLOT } from './periods';
import { Week } from './week';

/** The next one that is likely: the same hours on the following day. */
function after(last: Period | undefined): Omit<Period, 'key'> {
  if (!last) {
    return { day: 'MONDAY', from: '09:00', to: '12:00', slotMinutes: 30 };
  }
  const { from, to, slotMinutes } = last;
  return { day: DAYS[(DAYS.indexOf(last.day) + 1) % DAYS.length] ?? 'MONDAY', from, to, slotMinutes };
}

type State = { now: 'untouched' | 'changed' | 'saved' } | { now: 'refused'; problem: Problem };

/** A week of working hours, which repeats. Patients can book the times that fit in. */
export function HoursForm({ id, hours }: Readonly<{ id: string; hours: WorkingHours[] }>) {
  const t = useTranslations('office.hours');
  const common = useTranslations('common');
  const [periods, setPeriods] = useState<Period[]>(() =>
    hours.map(({ day, from, to, slotMinutes = 30 }, key) => ({
      key,
      day,
      from: from.slice(0, 5),
      to: to.slice(0, 5),
      slotMinutes,
    })),
  );
  const [openKey, setOpenKey] = useState<number | null>(null);
  const [state, setState] = useState<State>({ now: 'untouched' });
  const [busy, start] = useTransition();
  const loaded = useLoaded();
  const open = periods.find(({ key }) => key === openKey);
  const update = (changed: Period[]) => {
    setPeriods(changed);
    setState({ now: 'changed' });
  };
  const add = () => {
    const key = Math.max(-1, ...periods.map((one) => one.key)) + 1;
    update([...periods, { ...after(periods.at(-1)), key }]);
    setOpenKey(key);
  };
  const save = () =>
    start(async () => {
      const problem = await saveHours(
        id,
        periods.map(({ day, from, to, slotMinutes }) => ({ day, from, to, slotMinutes })),
      );
      setState(problem ? { now: 'refused', problem } : { now: 'saved' });
    });
  return (
    // Not an action: React would set every list back to its first choice after it
    <form
      className={styles.form}
      aria-labelledby="hours"
      onSubmit={(event) => {
        event.preventDefault();
        const unfinished = periods.find((one) => !isComplete(one));
        if (unfinished) {
          flushSync(() => setOpenKey(unfinished.key));
          event.currentTarget.reportValidity();
          return;
        }
        save();
      }}
    >
      <h2 id="hours">{t('title')}</h2>
      {periods.length === 0 && <p>{t('none')}</p>}
      <Week periods={periods} open={openKey} onOpen={setOpenKey} />
      {open ? (
        <PeriodFields
          // The key makes the fields new ones when others are opened, and what was half typed doesn't move along
          key={open.key}
          period={open}
          onChange={(change) => update(periods.map((one) => (one === open ? { ...one, ...change } : one)))}
          onRemove={() => update(periods.filter((one) => one !== open))}
        />
      ) : (
        periods.length > 0 && <p className={own.note}>{t('hint')}</p>
      )}
      {state.now === 'refused' && <ProblemNote problem={state.problem} />}
      <div className={styles.end}>
        <button className={button.main} type="submit" disabled={busy || !loaded}>
          {t('save')}
        </button>
        <button className={button.quiet} type="button" onClick={add}>
          <Icon name="plus" />
          {t('add')}
        </button>
        <p role="status">
          {!busy && state.now === 'saved' && common('saved')}
          {!busy && state.now === 'changed' && t('unsaved')}
        </p>
      </div>
      <p className={own.note}>{t('stay')}</p>
    </form>
  );
}

function PeriodFields({
  period: { day, from, to, slotMinutes },
  onChange,
  onRemove,
}: Readonly<{ period: Period; onChange: (change: Partial<Period>) => void; onRemove: () => void }>) {
  const t = useTranslations('office.hours');
  return (
    <div className={`${styles.row} ${own.open}`}>
      <div className={styles.fields}>
        <label>
          {t('day')}
          <select value={day} onChange={(event) => onChange({ day: event.target.value as WorkingHours['day'] })}>
            {DAYS.map((one) => (
              <option key={one} value={one}>
                {t(`days.${one}`)}
              </option>
            ))}
          </select>
        </label>
        <label>
          {t('from')}
          <input type="time" value={from} onChange={(event) => onChange({ from: event.target.value })} required />
        </label>
        <label>
          {t('until')}
          <input type="time" value={to} onChange={(event) => onChange({ to: event.target.value })} required />
        </label>
        <label>
          {t('minutes')}
          <input
            type="number"
            min={SLOT.least}
            max={SLOT.most}
            value={slotMinutes}
            onChange={(event) => onChange({ slotMinutes: Number(event.target.value) })}
            required
          />
        </label>
      </div>
      <button
        className={button.quiet}
        type="button"
        aria-label={t('removeFor', { day: t(`days.${day}`), from, until: to })}
        onClick={onRemove}
      >
        {t('remove')}
      </button>
    </div>
  );
}
