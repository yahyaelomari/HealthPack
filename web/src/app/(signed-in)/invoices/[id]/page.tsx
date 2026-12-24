import type { Metadata } from 'next';
import Link from 'next/link';
import { InvoiceLines } from '@/components/invoice-lines';
import { PaymentHistory } from '@/components/payment-history';
import { ProblemNote } from '@/components/problem-note';
import { type Invoice, invoice, isLate, stateInWords } from '@/lib/invoices';
import { inWords } from '@/lib/money';
import { type Claim, claimsOf, isOpen, type Payment, paymentsOf } from '@/lib/payments';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import styles from '../invoices.module.css';
import { Confirming, Pay } from './paying';

export const metadata: Metadata = { title: 'Invoice' };

/** Stripe leads back here with `?paid`. */
export default async function OneInvoice({ params, searchParams }: PageProps<'/invoices/[id]'>) {
  const [{ id }, { paid }] = await Promise.all([params, searchParams]);
  const [answer, payments, claims] = await Promise.all([invoice(id), paymentsOf(id), claimsOf(id)]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { number, issuedOn, voidReason } = answer.data;
  const times = clinicTimes(settings().clinicTimeZone);
  const today = times.isoDay(new Date());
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
      {claims.ok ? <Insurers claims={claims.data} /> : <ProblemNote problem={claims.problem} />}
      {payments.ok ? <PaymentHistory payments={payments.data} times={times} /> : <ProblemNote problem={payments.problem} />}
      {payments.ok && claims.ok && (
        <WayToPay invoice={answer.data} payments={payments.data} claims={claims.data} cameBack={paid !== undefined} />
      )}
      <p>
        <Link href="/invoices">All your invoices</Link>
      </p>
    </>
  );
}

function Insurers({ claims }: Readonly<{ claims: Claim[] }>) {
  return claims
    .filter(({ status }) => status !== 'ACCEPTED') // what an insurer pays is in the sums above
    .map(({ id, status, insurer, reason }) => (
      <p key={id}>
        {status === 'OPEN'
          ? `We asked ${insurer} what they pay. You can pay the rest here once we have their answer.`
          : `${insurer} doesn’t pay for this.${reason ? ` They say: ${reason}` : ''}`}
      </p>
    ));
}

function WayToPay({
  invoice: { id, status, amountDue },
  payments,
  claims,
  cameBack,
}: Readonly<{ invoice: Invoice; payments: Payment[]; claims: Claim[]; cameBack: boolean }>) {
  const begun = payments.some(isOpen);
  // The invoice and its payments are two answers, and the money can arrive between them
  const inBetween = status === 'ISSUED' && payments.some((payment) => payment.status === 'PAID');
  if (inBetween || (cameBack && begun)) {
    return <Confirming />;
  }
  if (status !== 'ISSUED' || claims.some((claim) => claim.status === 'OPEN')) {
    return null;
  }
  return <Pay id={id} amount={inWords(amountDue)} begun={begun} />;
}
