import type { Metadata } from 'next';
import Link from 'next/link';
import { InvoiceLines } from '@/components/invoice-lines';
import { ProblemNote } from '@/components/problem-note';
import { invoice, prices, stateInWords } from '@/lib/invoices';
import { patientNames } from '@/lib/practice';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import styles from '../billing.module.css';
import { AddLine, Issue, MarkVoid, RemoveLine } from './invoice-forms';

export const metadata: Metadata = { title: 'Invoice' };

/** Where an administrator checks a draft before the patient gets it. */
export default async function CheckInvoice({ params }: PageProps<'/billing/[id]'>) {
  const { id } = await params;
  const answer = await invoice(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { number, status, patientId, createdAt, issuedOn, voidReason, lines } = answer.data;
  const isDraft = status === 'DRAFT';
  const [names, list] = await Promise.all([patientNames([patientId]), isDraft ? prices() : null]);
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>{number === null ? 'Draft of an invoice' : `Invoice ${number}`}</h1>
      <div>
        <p>For {names.get(patientId) ?? 'a patient whose name can’t be shown right now'}</p>
        <p>
          {stateInWords(answer.data, times.isoDay(new Date()))}.{' '}
          {issuedOn === null ? `Made on ${times.day(createdAt)}` : `Issued on ${dateOnly(issuedOn)}`}
        </p>
        {voidReason && <p>Reason: {voidReason}</p>}
      </div>
      {lines.length === 0 ? (
        <p>Nothing is on it yet.</p>
      ) : (
        <InvoiceLines
          invoice={answer.data}
          actionFor={
            isDraft ? (line) => <RemoveLine id={id} lineId={line.id} about={line.description} /> : undefined
          }
        />
      )}
      {list && !list.ok && <ProblemNote problem={list.problem} />}
      {list?.ok && <AddLine id={id} prices={list.data} />}
      <div className={styles.steps}>
        {isDraft && lines.length > 0 && <Issue id={id} />}
        {(isDraft || status === 'ISSUED') && <MarkVoid id={id} />}
      </div>
      <p>
        <Link href={`/billing?status=${status}`}>Back to the list</Link>
      </p>
    </>
  );
}
