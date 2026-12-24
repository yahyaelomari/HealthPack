import type { Metadata } from 'next';
import Link from 'next/link';
import button from '@/components/button.module.css';
import { NotLinked } from '@/components/not-linked';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { labOrdersOf } from '@/lib/lab';
import { statusInWords } from '@/lib/lab-words';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from './results.module.css';

export const metadata: Metadata = { title: 'Your lab results' };

export default async function LabResults({ searchParams }: PageProps<'/results'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await labOrdersOf(who.data.patientId, pageNumber(page));
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { orders, page: shown, totalPages } = answer.data;
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>Your lab results</h1>
      {orders.length === 0 ? (
        <p>There is nothing here yet. When a practitioner orders a test for you, you can follow it here.</p>
      ) : (
        <ul className={styles.list}>
          {orders.map(({ id, display, status, orderedAt }) => (
            <li key={id}>
              <div>
                <h2>{display}</h2>
                <p>
                  Ordered on {times.day(orderedAt)}. {statusInWords(status)}
                </p>
              </div>
              {status === 'RESULTED' && (
                <Link className={button.quiet} href={`/results/${id}`} aria-label={`See the values of ${display}`}>
                  See the values
                </Link>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/results?page=${number}`} />
    </>
  );
}
