import Link from 'next/link';
import type { ReactNode } from 'react';
import type { Answer } from '@/lib/answer';
import { clock, figures } from '@/lib/clock';
import { flagInWords, lookOfFlag, normalRange } from '@/lib/lab-words';
import type { Happening, LabValue, PatientRecord } from '@/lib/record';
import { named } from '@/lib/terms';
import { capital } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import { allWords } from '@/lib/words';
import { Card, Columns } from './card';
import { inWords, lookOf } from './happening-words';
import { Item, Items } from './items';
import styles from './patient-record.module.css';
import { ProblemNote } from './problem-note';
import { RangeScale } from './range-scale';
import { DayStar, Star } from './star';

interface Props {
  record: PatientRecord;
  /** Where one lab value over time is. */
  valuesAt: string;
  /** Where a visit can be opened, for those who may. */
  visitsAt?: string;
}

/** Everything about a patient on one page. The patient and the practitioner see the same. */
export async function PatientRecordView({ record, valuesAt, visitsAt }: Readonly<Props>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  return (
    <Columns
      main={
        <>
          <Part title={t('record.labValues')} answer={record.labValues} none={t('record.noValues')}>
            {(values) => <LabValues values={values} valuesAt={valuesAt} />}
          </Part>
          <Part title={t('record.lately')} answer={record.timeline} none={t('record.nothingYet')}>
            {(happenings) => <Timeline happenings={happenings} visitsAt={visitsAt} />}
          </Part>
        </>
      }
      aside={
        <>
          <Part title={t('record.drugs')} answer={record.prescriptions} none={t('record.noDrugs')}>
            {(prescriptions) => (
              <Items>
                {prescriptions.map(({ id, display, dosage, supplyUntil, refillsLeft }) => (
                  <Item
                    key={id}
                    lead={<Star icon="pill" tone={supplyUntil ? 'emerald' : 'saffron'} />}
                    title={<bdi>{display}</bdi>}
                    about={<bdi>{dosage}</bdi>}
                  >
                    <small>
                      {supplyUntil
                        ? t('record.lastsUntil', { date: times.day(supplyUntil) })
                        : t('record.notPickedUp')}
                      <br />
                      {t('refills.left', { count: refillsLeft })}
                    </small>
                  </Item>
                ))}
              </Items>
            )}
          </Part>
          <Part title={t('record.upcoming')} answer={record.upcomingAppointments} none={t('record.noUpcoming')}>
            {(appointments) => (
              <Items>
                {appointments.map(({ id, startsAt, reason, practitioner }) => (
                  <Item
                    key={id}
                    lead={<DayStar number={times.pieces(times.isoDay(startsAt)).number} tone="cobalt" size={52} />}
                    title={capital(t('common.at', { day: times.day(startsAt), time: times.time(startsAt) }))}
                    about={[practitioner?.fullName, reason].filter(Boolean).join(t('common.comma'))}
                  />
                ))}
              </Items>
            )}
          </Part>
        </>
      }
    />
  );
}

function Part<T>({
  title,
  answer,
  none,
  children,
}: Readonly<{ title: string; answer: Answer<T[]>; none: string; children: (all: T[]) => ReactNode }>) {
  return (
    <Card title={title}>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && (answer.data.length === 0 ? <p className={styles.none}>{none}</p> : children(answer.data))}
    </Card>
  );
}

async function LabValues({ values, valuesAt }: Readonly<{ values: LabValue[]; valuesAt: string }>) {
  const [t, times, say] = await Promise.all([allWords(), clock(), figures()]);
  return (
    <ul className={styles.values}>
      {values.map((value) => {
        const normal = normalRange(value, t, say);
        const { icon, tone } = lookOfFlag(value.flag);
        const [low, high] = [limitOf(value.referenceLow), limitOf(value.referenceHigh)];
        return (
          <li key={value.code}>
            <Link href={`${valuesAt}/${encodeURIComponent(value.code)}`}>
              {named(value.display, (term) => t(`terms.${term}`))}
            </Link>
            <p className={styles.measured}>
              <bdi>
                <strong>{say(value.value)}</strong> {unitInWords(value.unit)}
              </bdi>
            </p>
            <RangeScale
              value={Number(value.value)}
              low={low}
              high={high}
              tone={tone}
              lowText={low === null ? null : say(low)}
              highText={high === null ? null : say(high)}
            />
            <p className={styles.meaning}>
              <Star icon={icon} tone={tone} size={30} />
              {flagInWords(value.flag, t)}
            </p>
            {normal && <small>{t('range.normal', { range: normal })}</small>}
            <small>{capital(times.day(value.measuredAt))}</small>
          </li>
        );
      })}
    </ul>
  );
}

/** GraphQL sends decimal numbers as text. */
const limitOf = (limit: string | number | null) => (limit === null ? null : Number(limit));

async function Timeline({
  happenings,
  visitsAt,
}: Readonly<{ happenings: Happening[]; visitsAt: string | undefined }>) {
  const [t, times, say] = await Promise.all([allWords(), clock(), figures()]);
  return (
    <ol className={styles.timeline}>
      {happenings.map((one) => {
        const { title, detail } = inWords(one, t, say);
        return (
          <li key={`${one.kind} ${one.id}`}>
            <Star {...lookOf(one)} size={54} />
            <div>
              {visitsAt && one.kind === 'VISIT' ? (
                <Link href={`${visitsAt}/${one.encounterId}`}>{title}</Link>
              ) : (
                <strong>{title}</strong>
              )}
              {detail && <span>{one.kind === 'OBSERVATION' ? <bdi dir="ltr">{detail}</bdi> : detail}</span>}
            </div>
            <time dateTime={one.happenedAt}>
              {capital(t('common.at', { day: times.day(one.happenedAt), time: times.time(one.happenedAt) }))}
            </time>
          </li>
        );
      })}
    </ol>
  );
}
