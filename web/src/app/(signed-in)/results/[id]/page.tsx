import type { Metadata } from 'next';
import Link from 'next/link';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { labReport } from '@/lib/lab';
import { flagInWords, isCritical, normalRange, statusInWords } from '@/lib/lab-words';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from '../results.module.css';

export const metadata: Metadata = { title: 'Lab result' };

export default async function LabReport({ params }: PageProps<'/results/[id]'>) {
  const answer = await labReport((await params).id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { order, values } = answer.data;
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>{order.display}</h1>
      <p>
        Ordered on {times.day(order.orderedAt)}. {statusInWords(order.status)}
      </p>
      {values.some(({ flag }) => isCritical(flag)) && (
        <div className={styles.urgent}>
          <h2>A value here needs attention quickly</h2>
          <p>
            The clinic is alerted about it automatically. If you feel unwell, don’t wait for a call: phone the clinic,
            or the emergency number.
          </p>
        </div>
      )}
      {values.length > 0 && (
        <div className={table.scroll}>
          <table className={table.table}>
            <thead>
              <tr>
                <th scope="col">Test</th>
                <th scope="col">Your value</th>
                <th scope="col">Normal</th>
              </tr>
            </thead>
            <tbody>
              {values.map((value) => (
                <tr key={value.id} data-outside={value.flag !== null && value.flag !== 'NORMAL'}>
                  <th scope="row">
                    <Link href={`/results/values/${encodeURIComponent(value.code)}`}>{value.display}</Link>
                  </th>
                  <td>
                    <strong>{value.value}</strong> {value.unit}
                    <span className={styles.meaning}>{flagInWords(value.flag)}</span>
                  </td>
                  <td>{normalRange(value) ?? '–'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p>
        A value outside the normal range isn’t always a problem, and a normal one doesn’t rule everything out. Ask your
        practitioner what yours means for you.
      </p>
      <p>
        <Link href="/results">All your lab results</Link>
      </p>
    </>
  );
}
