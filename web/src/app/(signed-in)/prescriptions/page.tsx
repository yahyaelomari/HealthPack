import type { Metadata } from 'next';
import { NotLinked } from '@/components/not-linked';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { prescriptionsOf, stateInWords } from '@/lib/prescriptions';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from './page.module.css';

export const metadata: Metadata = { title: 'Your prescriptions' };

export default async function Prescriptions({ searchParams }: PageProps<'/prescriptions'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await prescriptionsOf(who.data.patientId, pageNumber(page));
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { prescriptions, page: shown, totalPages } = answer.data;
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>Your prescriptions</h1>
      {prescriptions.length === 0 ? (
        <p>There is nothing here yet. When a practitioner prescribes something, you find it here.</p>
      ) : (
        <ul className={styles.list}>
          {prescriptions.map((one) => (
            <li key={one.id} data-status={one.status.toLowerCase()}>
              <div className={styles.head}>
                <h2>{one.display}</h2>
                <p className={styles.state}>{stateInWords(one)}</p>
              </div>
              <p className={styles.dosage}>{one.dosage}</p>
              {one.status === 'CANCELLED' && one.cancelReason && <p>Reason: {one.cancelReason}</p>}
              <p className={styles.origin}>
                {one.practitionerName ? `From ${one.practitionerName}, ` : 'From '}
                {times.day(one.issuedAt)}. Enough for {one.daysSupply === 1 ? '1 day' : `${one.daysSupply} days`} each
                time.
              </p>
            </li>
          ))}
        </ul>
      )}
      <p>Questions about a medicine, or side effects? Ask your practitioner or the pharmacist before you stop it.</p>
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/prescriptions?page=${number}`} />
    </>
  );
}
