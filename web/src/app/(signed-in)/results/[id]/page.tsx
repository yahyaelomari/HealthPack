import type { Metadata } from 'next';
import Link from 'next/link';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { labReport } from '@/lib/lab';
import { flagInWords, isCritical, normalRange, statusInWords } from '@/lib/lab-words';
import { me } from '@/lib/me';
import { patientNames } from '@/lib/practice';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import styles from '../results.module.css';

export const metadata: Metadata = { title: 'Lab result' };

/** For the patient, and for the practitioner who follows an alert. */
export default async function LabReport({ params }: PageProps<'/results/[id]'>) {
  const [answer, who] = await Promise.all([labReport((await params).id), me()]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { order, values } = answer.data;
  const isMine = who.ok && who.data.patientId === order.patientId;
  const patientName = isMine ? null : (await patientNames([order.patientId])).get(order.patientId);
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>{order.display}</h1>
      <div>
        {!isMine && <p>For {patientName ?? 'a patient whose name can’t be shown right now'}</p>}
        <p>
          Ordered on {times.day(order.orderedAt)}. {statusInWords(order.status)}
        </p>
      </div>
      {isMine && values.some(({ flag }) => isCritical(flag)) && (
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
                <th scope="col">{isMine ? 'Your value' : 'Value'}</th>
                <th scope="col">Normal</th>
              </tr>
            </thead>
            <tbody>
              {values.map((value) => (
                <tr key={value.id} data-outside={value.flag !== null && value.flag !== 'NORMAL'}>
                  <th scope="row">
                    {isMine ? (
                      <Link href={`/results/values/${encodeURIComponent(value.code)}`}>{value.display}</Link>
                    ) : (
                      value.display
                    )}
                  </th>
                  <td>
                    <strong>{value.value}</strong> {unitInWords(value.unit)}
                    <span className={styles.meaning}>{flagInWords(value.flag)}</span>
                  </td>
                  <td>{normalRange(value) ?? '–'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {isMine && (
        <>
          <p>
            A value outside the normal range isn’t always a problem, and a normal one doesn’t rule everything out. Ask
            your practitioner what yours means for you.
          </p>
          <p>
            <Link href="/results">All your lab results</Link>
          </p>
        </>
      )}
    </>
  );
}
