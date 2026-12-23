import type { Metadata } from 'next';
import Link from 'next/link';
import { InvoiceLines } from '@/components/invoice-lines';
import { ProblemNote } from '@/components/problem-note';
import { invoice, isLate, stateInWords } from '@/lib/invoices';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import styles from '../invoices.module.css';

export const metadata: Metadata = { title: 'Invoice' };

export default async function OneInvoice({ params }: PageProps<'/invoices/[id]'>) {
  const answer = await invoice((await params).id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { number, issuedOn, voidReason } = answer.data;
  const today = clinicTimes(settings().clinicTimeZone).isoDay(new Date());
  return (
    <>
      <h1>Invoice {number}</h1>
      <div>
        <p className={styles.state} data-late={isLate(answer.data, today)}>
          {stateInWords(answer.data, today)}
        </p>
        {issuedOn && <p>Issued on {dateOnly(issuedOn)}</p>}
        {voidReason && <p>Reason: {voidReason}</p>}
      </div>
      <InvoiceLines invoice={answer.data} />
      <p>
        <Link href="/invoices">All your invoices</Link>
      </p>
    </>
  );
}
