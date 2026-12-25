'use client';

import { useActionState } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import closed from '@/components/closed-form.module.css';
import fields from '@/components/fields.module.css';
import { Icon } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import type { Price } from '@/lib/invoices';
import { moneyIn } from '@/lib/money';
import { named } from '@/lib/terms';
import { addLine, issue, markVoid, removeLine } from '../actions';
import styles from '../billing.module.css';

export function AddLine({ id, prices }: Readonly<{ id: string; prices: Price[] }>) {
  const t = useTranslations();
  const inWords = moneyIn(useLocale());
  const [problem, submit, busy] = useActionState(addLine.bind(null, id), null);
  return (
    <>
      <form className={styles.add} action={submit}>
        <label className={fields.field}>
          {t('office.invoice.what')}
          <select name="code" required>
            {prices.map(({ code, description, unitPrice }) => (
              <option key={code} value={code}>
                {t('office.invoice.price', {
                  what: named(description, (term) => t(`terms.${term}`)),
                  amount: inWords(unitPrice),
                })}
              </option>
            ))}
          </select>
        </label>
        <label className={fields.field}>
          {t('office.invoice.times')}
          <input name="quantity" type="number" min={1} max={999} defaultValue={1} required />
        </label>
        <button className={button.quiet} type="submit" disabled={busy}>
          <Icon name="plus" />
          {t('office.invoice.add')}
        </button>
      </form>
      {problem && <ProblemNote problem={problem} />}
    </>
  );
}

export function RemoveLine({ id, lineId, about }: Readonly<{ id: string; lineId: string; about: string }>) {
  const t = useTranslations('office.invoice');
  const [problem, submit, busy] = useActionState(removeLine.bind(null, id, lineId), null);
  return (
    <form action={submit}>
      <button
        className={`${button.quiet} ${styles.remove}`}
        type="submit"
        disabled={busy}
        aria-label={t('removeFor', { what: about })}
      >
        <span className={styles.short}>
          <Icon name="cross" />
        </span>
        <span className={styles.long}>{t('remove')}</span>
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

export function Issue({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('office.invoice');
  const [problem, submit, busy] = useActionState(issue.bind(null, id), null);
  return (
    <form className={styles.issue} action={submit}>
      <p>{t('readyText')}</p>
      <button className={`${button.main} ${button.big}`} type="submit" disabled={busy}>
        {t('issue')}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

/** Closed at first, and it asks for a reason: an invoice that is void stays void. */
export function MarkVoid({ id, isDraft = false }: Readonly<{ id: string; isDraft?: boolean }>) {
  const t = useTranslations('office.invoice.void');
  const [problem, submit, busy] = useActionState(markVoid.bind(null, id), null);
  return (
    <details className={closed.closed} open={problem ? true : undefined}>
      <summary>{t(isDraft ? 'startDraft' : 'start')}</summary>
      <form action={submit}>
        <label htmlFor="reason">{t('why')}</label>
        <textarea id="reason" name="reason" rows={2} maxLength={500} dir="auto" required />
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          {t('sure')}
        </button>
      </form>
    </details>
  );
}
