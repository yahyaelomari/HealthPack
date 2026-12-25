import Link from 'next/link';
import type { ReactNode } from 'react';
import button from '@/components/button.module.css';
import { Card, Columns, Stack } from '@/components/card';
import { Icon } from '@/components/icon';
import { InvoiceLines } from '@/components/invoice-lines';
import { PageHead } from '@/components/page-head';
import { PaymentHistory } from '@/components/payment-history';
import { ProblemNote } from '@/components/problem-note';
import { Star } from '@/components/star';
import { Wall } from '@/components/wall';
import { amounts, clock } from '@/lib/clock';
import { type Invoice, invoice, isLate, stateInWords } from '@/lib/invoices';
import { type Claim, claimsOf, isOpen, type Payment, paymentsOf } from '@/lib/payments';
import { allWords, titled, words } from '@/lib/words';
import styles from './page.module.css';
import { Confirming, Pay } from './paying';

export const generateMetadata = () => titled('invoice');

/** Stripe leads back here with `?paid`. */
export default async function OneInvoice({ params, searchParams }: PageProps<'/invoices/[id]'>) {
  const [{ id }, { paid }] = await Promise.all([params, searchParams]);
  const [answer, payments, claims, t, times] = await Promise.all([
    invoice(id),
    paymentsOf(id),
    claimsOf(id),
    allWords(),
    clock(),
  ]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { number, status, issuedOn, voidReason } = answer.data;
  const today = times.isoDay(new Date());
  const main = (
    <>
      <InvoiceLines invoice={answer.data} />
      {claims.ok ? <Insurers claims={claims.data} /> : <ProblemNote problem={claims.problem} />}
      {payments.ok ? (
        <>
          <PaymentHistory payments={payments.data} />
          {status === 'ISSUED' && payments.data.every((one) => one.status === 'EXPIRED') && (
            <Card title={t('payments.title')}>
              <p className={styles.muted}>{t('patient.invoice.notYet')}</p>
            </Card>
          )}
        </>
      ) : (
        <ProblemNote problem={payments.problem} />
      )}
    </>
  );
  const next =
    payments.ok && claims.ok
      ? await whatIsNext({
          invoice: answer.data,
          payments: payments.data,
          claims: claims.data,
          cameBack: paid !== undefined,
        })
      : null;
  return (
    <>
      <PageHead
        title={t.rich('patient.invoices.number', { number: number ?? '', bdi: (code) => <bdi dir="ltr">{code}</bdi> })}
        about={
          <>
            {issuedOn && <p>{t('patient.invoice.issued', { date: times.dateOnly(issuedOn) })}</p>}
            <p className={isLate(answer.data, today) ? styles.late : undefined}>
              {stateInWords(answer.data, today, t, times)}
            </p>
            {voidReason && (
              <p>
                <bdi>{t('common.reason', { reason: voidReason })}</bdi>
              </p>
            )}
          </>
        }
        back={{ href: '/invoices', label: t('patient.invoice.all') }}
      />
      {next ? <Columns main={main} aside={next} /> : <Stack>{main}</Stack>}
    </>
  );
}

async function Insurers({ claims }: Readonly<{ claims: Claim[] }>) {
  const t = await words('patient.invoice');
  const bdi = (name: ReactNode) => <bdi>{name}</bdi>;
  return claims
    .filter(({ status }) => status !== 'ACCEPTED') // what an insurer pays is in the sums above
    .map(({ id, status, insurer, reason }) => (
      <Card key={id} shade={status === 'OPEN' ? 'saffron' : 'white'}>
        <div className={styles.insurer}>
          <Star icon={status === 'OPEN' ? 'clock' : 'cross'} tone={status === 'OPEN' ? 'saffron' : 'pale'} size={44} />
          <p>
            {status === 'OPEN' && t.rich('asked', { insurer, bdi })}
            {status !== 'OPEN' && reason && t.rich('deniedWhy', { insurer, reason, bdi })}
            {status !== 'OPEN' && !reason && t.rich('denied', { insurer, bdi })}
          </p>
        </div>
      </Card>
    ));
}

/** Paying, waiting for the money, or thanks for it. */
async function whatIsNext({
  invoice: { id, status, amountDue },
  payments,
  claims,
  cameBack,
}: Readonly<{ invoice: Invoice; payments: Payment[]; claims: Claim[]; cameBack: boolean }>) {
  const begun = payments.some(isOpen);
  const arrived = payments.some((payment) => payment.status === 'PAID');
  // The invoice and its payments are two answers, and the money can arrive between them
  const inBetween = status === 'ISSUED' && arrived;
  if (inBetween || (cameBack && begun)) {
    return (
      <Sheet>
        <Confirming />
      </Sheet>
    );
  }
  const [t, inWords] = await Promise.all([words('patient.invoice'), amounts()]);
  if (status === 'PAID' && arrived) {
    return (
      <Sheet star={<Star icon="check" tone="emerald" size={150} edge="white" />}>
        <h2>{t('thanks')}</h2>
        <p className={styles.muted}>{t('receiptIs')}</p>
        <div>
          <Link className={button.quiet} href="/documents">
            <Icon name="download" />
            {t('receipt')}
          </Link>
        </div>
      </Sheet>
    );
  }
  if (status !== 'ISSUED' || claims.some((claim) => claim.status === 'OPEN')) {
    return null;
  }
  const amount = inWords(amountDue);
  return (
    <Sheet>
      <h2>{t('toPay', { amount })}</h2>
      <Pay id={id} amount={amount} begun={begun} />
    </Sheet>
  );
}

/** A sheet that begins with a wall of tiles. */
function Sheet({ star, children }: Readonly<{ star?: ReactNode; children: ReactNode }>) {
  return (
    <div className={styles.sheet}>
      <div className={styles.wall} data-star={star !== undefined}>
        <Wall>{star}</Wall>
      </div>
      <div className={styles.words}>{children}</div>
    </div>
  );
}
