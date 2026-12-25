import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card, Cards } from '@/components/card';
import { Item, Items } from '@/components/items';
import type { IconName } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { Tabs } from '@/components/tabs';
import { invoicesCounted } from '@/lib/billing';
import { amounts, clock } from '@/lib/clock';
import { type InvoiceStatus, type InvoiceSummary, invoicesIn, isLate, stateInWords } from '@/lib/invoices';
import { pageNumber } from '@/lib/pages';
import { type Payment, stuckPayments } from '@/lib/payments';
import { allWords, titled } from '@/lib/words';
import styles from './billing.module.css';

export const generateMetadata = () => titled('billing');

const STATES: readonly InvoiceStatus[] = ['DRAFT', 'ISSUED', 'PAID', 'VOID'];
/** What somebody still has to do something about. */
const COUNTED = ['DRAFT', 'ISSUED'] as const;

const LOOK: Record<InvoiceStatus | 'LATE', { icon: IconName; tone: Tone }> = {
  DRAFT: { icon: 'document', tone: 'saffron' },
  ISSUED: { icon: 'card', tone: 'cobalt' },
  LATE: { icon: 'attention', tone: 'red' },
  PAID: { icon: 'check', tone: 'emerald' },
  VOID: { icon: 'cross', tone: 'pale' },
};

const hrefOf = (status: InvoiceStatus) => `/billing?status=${status}`;

export default async function Billing({ searchParams }: PageProps<'/billing'>) {
  const [{ status, page }, t] = await Promise.all([searchParams, allWords()]);
  const shown = STATES.find((one) => one === status) ?? 'DRAFT';
  const [answer, stuck, ...counted] = await Promise.all([
    invoicesIn(shown, pageNumber(page)),
    stuckPayments(),
    ...COUNTED.map(invoicesCounted),
  ]);
  return (
    <>
      <PageHead title={t('titles.billing')} />
      {stuck.ok && stuck.data.length > 0 && <Stuck payments={stuck.data} />}
      <Cards>
        {COUNTED.map((state, at) => {
          const count = counted[at];
          return (
            count?.ok && (
              <Card key={state}>
                <div className={styles.counted}>
                  <Star {...LOOK[state]} size={64} />
                  <p>
                    <strong>{t(`office.billing.count.${state}`, { count: count.data })}</strong>
                    {t(`office.billing.counted.${state}`)}
                  </p>
                </div>
              </Card>
            )
          );
        })}
      </Cards>
      <Tabs
        label={t('office.billing.states')}
        tabs={STATES.map((one) => ({ href: hrefOf(one), label: t(`office.billing.state.${one}`) }))}
        current={hrefOf(shown)}
      />
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.invoices.length === 0 && (
        <Card>
          <p>{t(`office.billing.none.${shown}`)}</p>
        </Card>
      )}
      {answer.ok && answer.data.invoices.length > 0 && <Invoices invoices={answer.data.invoices} />}
      {answer.ok && (
        <Pager
          page={answer.data.page}
          totalPages={answer.data.totalPages}
          hrefFor={(number) => `${hrefOf(shown)}&page=${number}`}
        />
      )}
    </>
  );
}

async function Invoices({ invoices }: Readonly<{ invoices: (InvoiceSummary & { patientName: string | null })[] }>) {
  const [t, times, inWords] = await Promise.all([allWords(), clock(), amounts()]);
  const today = times.isoDay(new Date());
  const aboutOf = (one: InvoiceSummary) => {
    const date = times.day(one.createdAt);
    if (one.status === 'DRAFT') {
      return t('office.billing.draft', { date });
    }
    const state = stateInWords(one, today, t, times);
    return one.number === null
      ? t('office.billing.voidDraft', { date, state })
      : t('office.billing.about', { number: one.number, state });
  };
  return (
    <Card tight>
      <Items>
        {invoices.map((one) => {
          const isDraft = one.status === 'DRAFT';
          const late = isLate(one, today);
          const name = one.patientName ?? t('common.nameMissing');
          const amount = inWords(one.total);
          return (
            <Item
              key={one.id}
              lead={<Star {...LOOK[late ? 'LATE' : one.status]} size={56} />}
              title={<bdi>{name}</bdi>}
              about={late ? <b className={styles.late}>{aboutOf(one)}</b> : aboutOf(one)}
            >
              <bdi className={styles.amount}>{amount}</bdi>
              <Link
                className={isDraft ? button.main : button.quiet}
                href={`/billing/${one.id}`}
                aria-label={t(isDraft ? 'office.billing.checkFor' : 'office.billing.openFor', { name, amount })}
              >
                {t(isDraft ? 'office.billing.check' : 'office.billing.open')}
              </Link>
            </Item>
          );
        })}
      </Items>
    </Card>
  );
}

/** Nobody would open a paid or old invoice to find out, so these come first. */
async function Stuck({ payments }: Readonly<{ payments: Payment[] }>) {
  const [t, times, inWords] = await Promise.all([allWords(), clock(), amounts()]);
  return (
    <Card title={t('office.billing.stuck.title')} shade="red">
      <p>{t('office.billing.stuck.text')}</p>
      <Items>
        {payments.map(({ id, invoiceId, amount, startedAt }) => (
          <Item
            key={id}
            lead={<Star icon="attention" tone="red" />}
            title={
              <Link href={`/billing/${invoiceId}`}>
                {t('office.billing.stuck.payment', { amount: inWords(amount) })}
              </Link>
            }
            about={t('office.billing.stuck.started', { date: times.day(startedAt) })}
          />
        ))}
      </Items>
    </Card>
  );
}
