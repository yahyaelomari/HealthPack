'use client';

import { useState } from 'react';
import button from '@/components/button.module.css';
import closed from '@/components/closed-form.module.css';
import { ConceptPicker } from '@/components/concept-picker';
import { ProblemNote } from '@/components/problem-note';
import { useKeptForm } from '@/components/use-kept-form';
import type { Problem } from '@/lib/answer';
import { unitInWords } from '@/lib/units';
import { PRIORITIES } from '@/lib/visit-words';
import { diagnose, finishVisit, measure, orderTest, resolve } from '../actions';
import styles from './visit.module.css';

export function Measure({ id }: Readonly<{ id: string }>) {
  const { problem, busy, round, onSubmit } = useKeptForm(measure.bind(null, id));
  return (
    <form key={round} className={styles.form} onSubmit={onSubmit}>
      <Measurement />
      {problem && <ProblemNote problem={problem} />}
      <button className={button.quiet} type="submit" disabled={busy}>
        Add the measurement
      </button>
    </form>
  );
}

/** A measurement with a usual unit is always written in it. Two units for one thing are how mistakes happen. */
function Measurement() {
  const [unit, setUnit] = useState<string | null>(null);
  return (
    <div className={styles.fields}>
      <ConceptPicker kind="MEASUREMENT" label="What" onChoose={(concept) => setUnit(concept.unit)} />
      <label>
        {unit ? `Value in ${unitInWords(unit)}` : 'Value'}
        <input name="value" type="number" step="0.001" required />
      </label>
      {unit ? (
        <input type="hidden" name="unit" value={unit} />
      ) : (
        <label>
          Unit
          <input name="unit" maxLength={32} required />
        </label>
      )}
    </div>
  );
}

export function Diagnose({ id }: Readonly<{ id: string }>) {
  const { problem, busy, round, onSubmit } = useKeptForm(diagnose.bind(null, id));
  return (
    <form key={round} className={styles.form} onSubmit={onSubmit}>
      <div className={styles.fields}>
        <ConceptPicker kind="DIAGNOSIS" label="Diagnosis" />
        <label>
          Since (optional)
          <input name="onsetDate" type="date" />
        </label>
      </div>
      {problem && <ProblemNote problem={problem} />}
      <button className={button.quiet} type="submit" disabled={busy}>
        Add the diagnosis
      </button>
    </form>
  );
}

export function Resolve({ id, about }: Readonly<{ id: string; about: string }>) {
  const { problem, busy, onSubmit } = useKeptForm(() => resolve(id));
  return (
    <form onSubmit={onSubmit}>
      <button className={button.quiet} type="submit" disabled={busy} aria-label={`It is over: ${about}`}>
        It is over
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

export function OrderTest({ id }: Readonly<{ id: string }>) {
  const { problem, busy, round, onSubmit } = useKeptForm(orderTest.bind(null, id));
  return (
    <form key={round} className={styles.form} onSubmit={onSubmit}>
      <div className={styles.fields}>
        <ConceptPicker kind="LAB_TEST" label="Test" />
        <label>
          How soon
          <select name="priority">
            {Object.entries(PRIORITIES).map(([priority, words]) => (
              <option key={priority} value={priority}>
                {words}
              </option>
            ))}
          </select>
        </label>
      </div>
      {problem && <ProblemNote problem={problem} />}
      <button className={button.quiet} type="submit" disabled={busy}>
        Order the test
      </button>
    </form>
  );
}

/** For what can't be taken back: closed at first, and it asks why. */
export function WithReason({
  action,
  open,
  about,
  question,
  submit,
}: Readonly<{
  action: (form: FormData) => Promise<Problem | null>;
  open: string;
  about: string;
  question: string;
  submit: string;
}>) {
  const { problem, busy, onSubmit } = useKeptForm(action);
  return (
    <details className={closed.closed}>
      <summary aria-label={`${open}: ${about}`}>{open}</summary>
      <form onSubmit={onSubmit}>
        <label>
          {question}
          <textarea name="reason" rows={2} maxLength={500} required />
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
  const { problem, busy, onSubmit } = useKeptForm(() => finishVisit(id));
  return (
    <form onSubmit={onSubmit}>
      <p>Once the visit is finished, nothing can be added, and billing gets a draft of the invoice.</p>
      {problem && <ProblemNote problem={problem} />}
      <button className={button.main} type="submit" disabled={busy}>
        Finish the visit
      </button>
    </form>
  );
}
