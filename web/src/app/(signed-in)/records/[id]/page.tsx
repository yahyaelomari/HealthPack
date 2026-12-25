import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card, Row } from '@/components/card';
import { Icon } from '@/components/icon';
import { LiveRecord } from '@/components/live-record';
import { PageHead } from '@/components/page-head';
import { PatientRecordView } from '@/components/patient-record';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, Star, toneOf } from '@/components/star';
import { clock } from '@/lib/clock';
import { type PatientRecord, recordOf } from '@/lib/record';
import { ageOn, type ClinicTimes } from '@/lib/times';
import { allWords, titled } from '@/lib/words';
import type { Speak } from '@/words/speak';
import { WriteTo } from '../../chat/chat-buttons';
import styles from './page.module.css';
import { RecordDeath } from './record-death';

export const generateMetadata = () => titled('patientRecord');

/** What a practitioner reads before and during a visit. */
export default async function Record({ params }: PageProps<'/records/[id]'>) {
  const { id } = await params;
  const answer = await recordOf(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const [t, times] = await Promise.all([allWords(), clock()]);
  const { firstName, lastName, mrn, birthDate, deceasedOn, closed } = answer.data;
  const name = `${firstName} ${lastName}`;
  const today = times.isoDay(new Date());
  const born =
    birthDate &&
    (deceasedOn
      ? t('age.born', { date: times.dateOnly(birthDate) })
      : t('age.bornAndAge', {
          date: times.dateOnly(birthDate),
          age: t('age.years', { years: ageOn(today, birthDate) }),
        }));
  return (
    <>
      <PageHead
        back={{ href: '/records', label: t('doctor.record.other') }}
        lead={<NameStar name={name} tone={toneOf(id)} size={104} />}
        title={name}
        about={
          <>
            {born && `${born}. `}
            {mrn && <span className={styles.number}>{t('age.record', { mrn })}</span>}
          </>
        }
      >
        {!closed && (
          <>
            <Link className={`${button.main} ${button.big}`} href={`/visits/new?patient=${id}`}>
              <Icon name="stethoscope" />
              {t('doctor.record.start')}
            </Link>
            <WriteTo whom={{ patientId: id }} label={t('doctor.record.write')} about={t('doctor.record.writeTo', { name })} />
          </>
        )}
      </PageHead>
      {closed && (
        <Card shade="saffron">
          <Row>
            <Star icon="lock" tone="saffron" size={44} />
            <strong>{whyClosed(answer.data, t, times)}</strong>
          </Row>
        </Card>
      )}
      <LiveRecord patientId={id} />
      <PatientRecordView record={answer.data} valuesAt={`/records/${id}/values`} visitsAt="/visits" />
      {!deceasedOn && <RecordDeath id={id} name={name} today={today} />}
    </>
  );
}

function whyClosed({ deceasedOn, birthDate }: PatientRecord, t: Speak, times: ClinicTimes): string {
  if (!deceasedOn) {
    return t('doctor.record.closed');
  }
  const date = times.dateOnly(deceasedOn);
  return birthDate
    ? t('doctor.record.diedAged', { date, age: t('age.years', { years: ageOn(deceasedOn, birthDate) }) })
    : t('doctor.record.died', { date });
}
