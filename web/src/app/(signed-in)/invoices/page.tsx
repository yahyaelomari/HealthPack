import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import type { IconName } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { amounts, clock } from '@/lib/clock';
import { type InvoiceStatus, invoicesOf, isLate, stateInWords } from '@/lib/invoices';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { allWords, titled } from '@/lib/words';
import styles from './invoices.module.css';

export const generateMetadata = () => titled('invoices');

const LOOK: Record<InvoiceStatus, { icon: IconName; tone: Tone }> = {
  DRAFT: { icon: 'pencil', tone: 'pale' },
  ISSUED: { icon: 'card', tone: 'saffron' },
  PAID: { icon: 'check', tone: 'emerald' },
  VOID: { icon: 'cross', tone: 'pale' },
};
const LATE = { icon: 'attention', tone: 'red' } as const;

export default async function Invoices({ searchParams }: PageProps<'/invoices'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [answer, t, times, inWords] = await Promise.all([
    invoicesOf(who.data.patientId, pageNumber(page)),
    allWords(),
    clock(),
    amounts(),
  ]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { invoices, page: shown, totalPages } = answer.data;
  const today = times.isoDay(new Date());
  return (
    <>
      <PageHead title={t('titles.invoices')} />
      {invoices.length === 0 ? (
        <Card>
          <p>{t('patient.invoices.none')}</p>
        </Card>
      ) : (
        <Card tight>
          <Items label={t('titles.invoices')}>
            {invoices.map((one) => {
              const { id, number, status, amountDue, total } = one;
              const toPay = status === 'ISSUED';
              const words = { number: number ?? '' };
              return (
                <Item
                  key={id}
                  lead={<Star {...(isLate(one, today) ? LATE : LOOK[status])} size={56} />}
                  title={t.rich('patient.invoices.number', { ...words, bdi: (code) => <bdi dir="ltr">{code}</bdi> })}
                  about={stateInWords(one, today, t, times)}
                >
                  {status === 'VOID' ? (
                    <s className={styles.void}>{inWords(total)}</s>
                  ) : (
                    <bdi className={styles.amount}>{inWords(toPay ? amountDue : total)}</bdi>
                  )}
                  <Link
                    className={toPay ? button.main : button.quiet}
                    href={`/invoices/${id}`}
                    aria-label={t(toPay ? 'patient.invoices.payIt' : 'patient.invoices.lookAt', words)}
                  >
                    {t(toPay ? 'patient.invoices.pay' : 'patient.invoices.look')}
                  </Link>
                </Item>
              );
            })}
          </Items>
        </Card>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/invoices?page=${number}`} />
    </>
  );
}
