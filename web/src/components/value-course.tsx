import Link from 'next/link';
import { clock, figures } from '@/lib/clock';
import { courseOf } from '@/lib/lab';
import { flagInWords, lookOfFlag, normalRange } from '@/lib/lab-words';
import { named } from '@/lib/terms';
import { capital } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import { allWords } from '@/lib/words';
import { Card } from './card';
import { type Back, PageHead } from './page-head';
import { ProblemNote } from './problem-note';
import { Star } from './star';
import table from './table.module.css';
import { ValueChart } from './value-chart';
import styles from './value-course.module.css';

/** One lab value of a patient over time, as a line and as a table. */
export async function ValueCourse({
  patientId,
  code,
  back,
}: Readonly<{ patientId: string; code: string; back: Back }>) {
  const answer = await courseOf(patientId, code);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const [t, times, say] = await Promise.all([allWords(), clock(), figures()]);
  const values = answer.data;
  const newest = values[0];
  if (!newest) {
    return <PageHead title={t('course.none')} back={back} />;
  }
  const name = named(newest.display, (term) => t(`terms.${term}`));
  // Another unit is another scale, and one line can't have two
  const drawn = values.filter(({ unit }) => unit === newest.unit).reverse();
  return (
    <>
      <PageHead title={name} about={t('course.times', { count: values.length })} back={back}>
        <Star {...lookOfFlag(newest.flag)} size={56} />
        <p className={styles.newest}>
          <strong>
            <bdi>
              {say(newest.value)} {unitInWords(newest.unit)}
            </bdi>
          </strong>
          {flagInWords(newest.flag, t)}
        </p>
      </PageHead>
      {drawn.length > 1 && (
        <Card>
          <ValueChart
            name={name}
            unit={unitInWords(newest.unit)}
            low={newest.referenceLow}
            high={newest.referenceHigh}
            points={drawn.map(({ id, value, measuredAt, flag }) => ({
              id,
              time: Date.parse(measuredAt),
              value,
              text: say(value),
              day: times.day(measuredAt),
              axisDay: times.dateOnly(times.isoDay(measuredAt)),
              words: flagInWords(flag, t),
              tone: lookOfFlag(flag).tone,
            }))}
          />
        </Card>
      )}
      <div className={table.scroll}>
        <table className={table.table}>
          <thead>
            <tr>
              <th scope="col">{t('course.measuredOn')}</th>
              <th scope="col">{t('course.value')}</th>
              <th scope="col">{t('course.meaning')}</th>
              <th scope="col">{t('course.normal')}</th>
            </tr>
          </thead>
          <tbody>
            {values.map((value) => (
              <tr key={value.id}>
                <th scope="row">
                  <Link href={`/results/${value.labOrderId}`}>{capital(times.day(value.measuredAt))}</Link>
                </th>
                <td>
                  <bdi>
                    <strong>{say(value.value)}</strong> {unitInWords(value.unit)}
                  </bdi>
                </td>
                <td>
                  <span className={styles.meaning}>
                    <Star {...lookOfFlag(value.flag)} size={26} />
                    {flagInWords(value.flag, t)}
                  </span>
                </td>
                <td>{normalRange(value, t, say) ?? '–'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
