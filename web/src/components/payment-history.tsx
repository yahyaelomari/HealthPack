import type { Payment } from '@/lib/payments';
import { inWords } from '@/lib/money';
import type { ClinicTimes } from '@/lib/times';
import styles from './payment-history.module.css';

/** What became of each attempt to pay. One that was never finished is only worth a line while it is open. */
export function PaymentHistory({
  payments,
  times,
  forStaff = false,
}: Readonly<{ payments: Payment[]; times: Pick<ClinicTimes, 'day'>; forStaff?: boolean }>) {
  const shown = payments.filter(({ status }) => status !== 'EXPIRED');
  if (shown.length === 0) {
    return null;
  }
  return (
    <section className={styles.history} aria-labelledby="payments">
      <h2 id="payments">Payments</h2>
      <ul>
        {shown.map((payment) => (
          <li key={payment.id}>
            <strong>{inWords(payment.amount)}</strong> {stateInWords(payment, times, forStaff)}
            {forStaff && payment.sessionId && (
              <span className={styles.reference}>
                In Stripe: <code>{payment.sessionId}</code>
              </span>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

function stateInWords({ status, startedAt, paidAt }: Payment, times: Pick<ClinicTimes, 'day'>, forStaff: boolean) {
  const started = times.day(startedAt);
  switch (status) {
    case 'STARTED':
    case 'WAITING':
      return `started on ${started}, not finished yet`;
    case 'PAID':
      return `paid on ${times.day(paidAt ?? startedAt)}`;
    case 'EXPIRED':
      return `started on ${started}, never finished`;
    case 'REFUNDING':
      return 'could not be used for this invoice. It is on its way back to the card';
    case 'REFUNDED':
      return 'could not be used for this invoice and went back to the card';
    case 'FAILED':
      return forStaff
        ? `started on ${started}, and nobody knows how it ended. Please look it up in Stripe`
        : `started on ${started}. Something went wrong, and the clinic is looking into it. If the money has left your account, please don’t pay again`;
  }
}
