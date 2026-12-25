'use client';

import { useState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import closed from '@/components/closed-form.module.css';
import { ConceptPicker } from '@/components/concept-picker';
import fields from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { useKeptForm } from '@/components/use-kept-form';
import type { Problem } from '@/lib/answer';
import { unitInWords } from '@/lib/units';
import { diagnose, finishVisit, measure, orderTest, resolve } from '../actions';
import styles from './visit.module.css';

export function Measure({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('doctor.measure');
  const { problem, busy, round, onSubmit } = useKeptForm(measure.bind(null, id));
  return (
    <form key={round} className={styles.form} onSubmit={onSubmit}>
      <Measurement>
        <button className={button.main} type="submit" disabled={busy}>
          {t('add')}
        </button>
      </Measurement>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

/** A measurement with a usual unit is always written in it. Two units for one thing are how mistakes happen. */
function Measurement({ children }: Readonly<{ children: React.ReactNode }>) {
  const t = useTranslations('doctor.measure');
  const [unit, setUnit] = useState<string | null>(null);
  return (
    <>
      <ConceptPicker kind="MEASUREMENT" label={t('what')} onChoose={(concept) => setUnit(concept.unit)} />
      <div className={fields.row}>
        <div className={fields.fields}>
          <label>
            <span>{unit ? t.rich('valueIn', { unit: unitInWords(unit), ltr: Unit }) : t('value')}</span>
            <input name="value" type="number" step="0.001" required />
          </label>
          {!unit && (
            <label>
              {t('unit')}
              <input name="unit" maxLength={32} dir="ltr" required />
            </label>
          )}
        </div>
        {unit && <input type="hidden" name="unit" value={unit} />}
        {children}
      </div>
    </>
  );
}

const Unit = (chunks: React.ReactNode) => <bdi dir="ltr">{chunks}</bdi>;

export function Diagnose({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('doctor.diagnose');
  const { problem, busy, round, onSubmit } = useKeptForm(diagnose.bind(null, id));
  return (
    <form key={round} className={styles.form} onSubmit={onSubmit}>
      <ConceptPicker kind="DIAGNOSIS" label={t('what')} />
      <div className={fields.row}>
        <div className={fields.fields}>
          <label>
            {t('onset')}
            <input name="onsetDate" type="date" />
          </label>
        </div>
        <button className={button.main} type="submit" disabled={busy}>
          {t('add')}
        </button>
      </div>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

export function Resolve({ id, about }: Readonly<{ id: string; about: string }>) {
  const t = useTranslations();
  const { problem, busy, onSubmit } = useKeptForm(() => resolve(id));
  const over = t('doctor.diagnose.over');
  return (
    <form onSubmit={onSubmit}>
      <button
        className={button.quiet}
        type="submit"
        disabled={busy}
        aria-label={t('common.of', { name: over, value: about })}
      >
        {over}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

const PRIORITIES = ['ROUTINE', 'URGENT', 'STAT'] as const;

export function OrderTest({ id }: Readonly<{ id: string }>) {
  const t = useTranslations();
  const { problem, busy, round, onSubmit } = useKeptForm(orderTest.bind(null, id));
  return (
    <form key={round} className={styles.form} onSubmit={onSubmit}>
      <ConceptPicker kind="LAB_TEST" label={t('doctor.order.what')} />
      <div className={fields.row}>
        <div className={fields.fields}>
          <label>
            {t('doctor.order.priority')}
            <select name="priority">
              {PRIORITIES.map((priority) => (
                <option key={priority} value={priority}>
                  {t(`priority.${priority}`)}
                </option>
              ))}
            </select>
          </label>
        </div>
        <button className={button.main} type="submit" disabled={busy}>
          {t('doctor.order.add')}
        </button>
      </div>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

/** For what can't be taken back: closed at first, and it asks why. `isGrave` shows that already before it is open. */
export function WithReason({
  action,
  open,
  about,
  question,
  submit,
  isGrave = false,
}: Readonly<{
  action: (form: FormData) => Promise<Problem | null>;
  open: string;
  about?: string;
  question: string;
  submit: string;
  isGrave?: boolean;
}>) {
  const t = useTranslations('common');
  const { problem, busy, onSubmit } = useKeptForm(action);
  return (
    <details className={isGrave ? closed.closed : `${closed.closed} ${closed.harmless}`}>
      <summary aria-label={about && t('of', { name: open, value: about })}>{open}</summary>
      <form onSubmit={onSubmit}>
        <label>
          {question}
          <textarea name="reason" rows={2} maxLength={500} dir="auto" required />
        </label>
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          {submit}
        </button>
      </form>
    </details>
  );
}

export function Finish({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('doctor.visit');
  const { problem, busy, onSubmit } = useKeptForm(() => finishVisit(id));
  return (
    <form onSubmit={onSubmit}>
      <button className={button.main} type="submit" disabled={busy}>
        {t('finish')}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
