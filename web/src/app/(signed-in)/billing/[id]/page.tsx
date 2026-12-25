import type { ReactNode } from 'react';
import { Card, Columns } from '@/components/card';
import { InvoiceLines } from '@/components/invoice-lines';
import { PageHead } from '@/components/page-head';
import { PaymentHistory } from '@/components/payment-history';
import { ProblemNote } from '@/components/problem-note';
import { clock } from '@/lib/clock';
import { invoice, prices, stateInWords } from '@/lib/invoices';
import { claimsOf, paymentsOf } from '@/lib/payments';
import { patientNames } from '@/lib/practice';
import { settings } from '@/lib/settings';
import { named } from '@/lib/terms';
import { allWords, titled } from '@/lib/words';
import { Claims, SubmitClaim } from './claims';
import { AddLine, Issue, MarkVoid, RemoveLine } from './invoice-forms';

export const generateMetadata = () => titled('invoice');

/** Where an administrator checks a draft before the patient gets it. */
export default async function CheckInvoice({ params }: PageProps<'/billing/[id]'>) {
  const [{ id }, t, times] = await Promise.all([params, allWords(), clock()]);
  const answer = await invoice(id);
  if (!answer.ok) {
    return (
      <>
        <PageHead title={t('titles.invoice')} back={{ href: '/billing', label: t('titles.billing') }} />
        <ProblemNote problem={answer.problem} />
      </>
    );
  }
  const { number, status, patientId, createdAt, issuedOn, voidReason, lines, total } = answer.data;
  const isDraft = status === 'DRAFT';
  const [names, list, payments, claims] = await Promise.all([
    patientNames([patientId]),
    isDraft ? prices() : null,
    isDraft ? null : paymentsOf(id),
    isDraft ? null : claimsOf(id),
  ]);
  const about = {
    who: names.get(patientId) ?? t('office.invoice.nameless'),
    state: stateInWords(answer.data, times.isoDay(new Date()), t, times),
    name: (who: ReactNode) => <bdi>{who}</bdi>,
  };
  const canAskInsurer = status === 'ISSUED' && claims?.ok && !claims.data.some((one) => one.status === 'OPEN');
  return (
    <>
      <PageHead
        title={number === null ? t('office.invoice.draft') : t('office.invoice.number', { number })}
        about={
          <>
            <p>
              {issuedOn === null
                ? t.rich('office.invoice.madeOn', { ...about, date: times.day(createdAt) })
                : t.rich('office.invoice.issuedOn', { ...about, date: times.dateOnly(issuedOn) })}
            </p>
            {voidReason && <p>{t('common.reason', { reason: voidReason })}</p>}
          </>
        }
        back={{ href: `/billing?status=${status}`, label: t('titles.billing') }}
      />
      <Columns
        main={
          <>
            <Card>
              {lines.length === 0 ? (
                <p>{t('office.invoice.nothing')}</p>
              ) : (
                <InvoiceLines
                  invoice={answer.data}
                  actionFor={
                    isDraft
                      ? (line) => (
                          <RemoveLine
                            id={id}
                            lineId={line.id}
                            about={named(line.description, (term) => t(`terms.${term}`))}
                          />
                        )
                      : undefined
                  }
                />
              )}
              {list && !list.ok && <ProblemNote problem={list.problem} />}
              {list?.ok && <AddLine id={id} prices={list.data} />}
            </Card>
            {payments && !payments.ok && <ProblemNote problem={payments.problem} />}
            {payments?.ok && <PaymentHistory payments={payments.data} forStaff />}
          </>
        }
        aside={
          <>
            {isDraft && (
              <Card title={t('office.invoice.ready')}>
                {lines.length > 0 && <Issue id={id} />}
                <MarkVoid id={id} isDraft />
              </Card>
            )}
            {claims && !claims.ok && <ProblemNote problem={claims.problem} />}
            {claims?.ok && (claims.data.length > 0 || canAskInsurer) && (
              <Claims claims={claims.data} currency={total.currency} zone={settings().clinicTimeZone}>
                {canAskInsurer && <SubmitClaim id={id} />}
              </Claims>
            )}
            {status === 'ISSUED' && (
              <Card title={t('office.invoice.void.title')}>
                <p>{t('office.invoice.void.about')}</p>
                <MarkVoid id={id} />
              </Card>
            )}
          </>
        }
      />
    </>
  );
}
