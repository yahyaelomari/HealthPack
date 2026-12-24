import Link from 'next/link';
import { courseOf } from '@/lib/lab';
import { flagInWords, normalRange } from '@/lib/lab-words';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import { ProblemNote } from './problem-note';
import table from './table.module.css';
import { ValueChart } from './value-chart';
import styles from './value-course.module.css';

/** One lab value of a patient over time, as a line and as a table. */
export async function ValueCourse({
  patientId,
  code,
  back,
}: Readonly<{ patientId: string; code: string; back: { href: string; label: string } }>) {
  const answer = await courseOf(patientId, code);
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
          <Link href={back.href}>{back.label}</Link>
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
          unit={unitInWords(newest.unit)}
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
              <th scope="col">Value</th>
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
                  <strong>{value.value}</strong> {unitInWords(value.unit)}
                  <span className={styles.meaning}>{flagInWords(value.flag)}</span>
                </td>
                <td>{normalRange(value) ?? '–'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p>
        <Link href={back.href}>{back.label}</Link>
      </p>
    </>
  );
}
