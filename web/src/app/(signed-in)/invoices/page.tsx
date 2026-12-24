import type { Metadata } from 'next';
import Link from 'next/link';
import button from '@/components/button.module.css';
import { NotLinked } from '@/components/not-linked';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { invoicesOf, isLate, stateInWords } from '@/lib/invoices';
import { me } from '@/lib/me';
import { inWords } from '@/lib/money';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from './invoices.module.css';

export const metadata: Metadata = { title: 'Your invoices' };

export default async function Invoices({ searchParams }: PageProps<'/invoices'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await invoicesOf(who.data.patientId, pageNumber(page));
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { invoices, page: shown, totalPages } = answer.data;
  const today = clinicTimes(settings().clinicTimeZone).isoDay(new Date());
  return (
    <>
      <h1>Your invoices</h1>
      {invoices.length === 0 ? (
        <p>There is nothing to pay. After a visit, the clinic checks the invoice first, and then you find it here.</p>
      ) : (
        <ul className={styles.list}>
          {invoices.map((one) => (
            <li key={one.id}>
              <div>
                <h2>Invoice {one.number}</h2>
                <p className={styles.state} data-late={isLate(one, today)}>
                  {stateInWords(one, today)}
                </p>
              </div>
              <div className={styles.end}>
                <span className={styles.amount}>{inWords(one.status === 'ISSUED' ? one.amountDue : one.total)}</span>
                <Link className={button.quiet} href={`/invoices/${one.id}`} aria-label={`Look at invoice ${one.number}`}>
                  Look at it
                </Link>
              </div>
            </li>
          ))}
        </ul>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/invoices?page=${number}`} />
    </>
  );
}
