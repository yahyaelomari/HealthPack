import type { Metadata } from 'next';
import Link from 'next/link';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { ValueChart } from '@/components/value-chart';
import { courseOf } from '@/lib/lab';
import { flagInWords, normalRange } from '@/lib/lab-words';
import { me } from '@/lib/me';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import styles from '../../results.module.css';

export const metadata: Metadata = { title: 'One value over time' };

export default async function ValueOverTime({ params }: PageProps<'/results/values/[code]'>) {
  const [who, { code }] = await Promise.all([me(), params]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await courseOf(who.data.patientId, decodeURIComponent(code));
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const values = answer.data;
  const newest = values[0];
  if (!newest) {
    return (
      <>
        <h1>Nothing was measured yet</h1>
        <p>
          <Link href="/results">All your lab results</Link>
        </p>
      </>
    );
  }
  const times = clinicTimes(settings().clinicTimeZone);
  // Another unit is another scale, and one line can't have two
  const drawn = values.filter(({ unit }) => unit === newest.unit).reverse();
  return (
    <>
      <h1>{newest.display}</h1>
      {drawn.length > 1 && (
        <ValueChart
          name={newest.display}
          unit={newest.unit}
          low={newest.referenceLow}
          high={newest.referenceHigh}
          points={drawn.map(({ id, value, measuredAt, flag }) => ({
            id,
            time: Date.parse(measuredAt),
            value,
            day: times.day(measuredAt),
            axisDay: dateOnly(times.isoDay(measuredAt)),
            words: flagInWords(flag),
            outside: flag !== null && flag !== 'NORMAL',
          }))}
        />
      )}
      <div className={table.scroll}>
        <table className={table.table}>
          <thead>
            <tr>
              <th scope="col">Measured on</th>
              <th scope="col">Your value</th>
              <th scope="col">Normal</th>
            </tr>
          </thead>
          <tbody>
            {values.map((value) => (
              <tr key={value.id} data-outside={value.flag !== null && value.flag !== 'NORMAL'}>
                <th scope="row">
                  <Link href={`/results/${value.labOrderId}`}>{times.day(value.measuredAt)}</Link>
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
      <p>
        <Link href="/results">All your lab results</Link>
      </p>
    </>
  );
}
