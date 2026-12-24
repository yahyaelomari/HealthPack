'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import closed from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import type { Price } from '@/lib/invoices';
import { inWords } from '@/lib/money';
import { addLine, issue, markVoid, removeLine } from '../actions';
import styles from '../billing.module.css';

export function AddLine({ id, prices }: Readonly<{ id: string; prices: Price[] }>) {
  const [problem, submit, busy] = useActionState(addLine.bind(null, id), null);
  return (
    <>
      <form className={styles.form} action={submit}>
        <label>
          What was done
          <select name="code" required>
            {prices.map(({ code, description, unitPrice }) => (
              <option key={code} value={code}>
                {description}, {inWords(unitPrice)}
              </option>
            ))}
          </select>
        </label>
        <label>
          Times
          <input name="quantity" type="number" min={1} max={999} defaultValue={1} required />
        </label>
        <button className={button.quiet} type="submit" disabled={busy}>
          Add it
        </button>
      </form>
      {problem && <ProblemNote problem={problem} />}
    </>
  );
}

export function RemoveLine({ id, lineId, about }: Readonly<{ id: string; lineId: string; about: string }>) {
  const [problem, submit, busy] = useActionState(removeLine.bind(null, id, lineId), null);
  return (
    <form action={submit}>
      <button className={button.quiet} type="submit" disabled={busy} aria-label={`Remove: ${about}`}>
        Remove
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

export function Issue({ id }: Readonly<{ id: string }>) {
  const [problem, submit, busy] = useActionState(issue.bind(null, id), null);
  return (
    <form action={submit}>
      <p>Once it is issued, the patient sees it, it has its number, and its lines can’t change any more.</p>
      <button className={button.main} type="submit" disabled={busy}>
        Issue the invoice
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

/** Closed at first, and it asks for a reason: an invoice that is void stays void. */
export function MarkVoid({ id }: Readonly<{ id: string }>) {
  const [problem, submit, busy] = useActionState(markVoid.bind(null, id), null);
  return (
    <details className={closed.closed} open={problem ? true : undefined}>
      <summary>Make this invoice void</summary>
      <form action={submit}>
        <label htmlFor="reason">Why does nobody have to pay it?</label>
        <textarea id="reason" name="reason" rows={2} maxLength={500} required />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          Make it void
        </button>
      </form>
    </details>
  );
}
