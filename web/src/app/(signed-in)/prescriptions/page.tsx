import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card, Row } from '@/components/card';
import type { IconName } from '@/components/icon';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Refills } from '@/components/refills';
import { Star, type Tone } from '@/components/star';
import { RecordTabs } from '@/components/tabs';
import { clock } from '@/lib/clock';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { type Prescription, prescriptionsOf, stateInWords } from '@/lib/prescriptions';
import { allWords, titled } from '@/lib/words';
import styles from './page.module.css';

export const generateMetadata = () => titled('prescriptions');

export default async function Prescriptions({ searchParams }: PageProps<'/prescriptions'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [answer, t] = await Promise.all([prescriptionsOf(who.data.patientId, pageNumber(page)), allWords()]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { prescriptions, page: shown, totalPages } = answer.data;
  return (
    <>
      <PageHead title={t('patient.record.title')} />
      <RecordTabs current="/prescriptions" />
      {prescriptions.length === 0 ? (
        <Card>
          <p>{t('patient.prescriptions.none')}</p>
        </Card>
      ) : (
        <ul className={styles.list}>
          {prescriptions.map((one) => (
            <li key={one.id}>
              <Drug prescription={one} />
            </li>
          ))}
        </ul>
      )}
      <Card>
        <Row>
          <Star icon="question" tone="saffron" size={52} />
          <p className={styles.questions}>{t('patient.prescriptions.questions')}</p>
          <Link className={button.quiet} href="/chat/new">
            {t('patient.write')}
          </Link>
        </Row>
      </Card>
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/prescriptions?page=${number}`} />
    </>
  );
}

function lookOf({ status, timesDispensed }: Prescription): { icon: IconName; tone: Tone } {
  switch (status) {
    case 'ACTIVE':
      return { icon: 'pill', tone: timesDispensed === 0 ? 'saffron' : 'emerald' };
    case 'COMPLETED':
      return { icon: 'check', tone: 'pale' };
    case 'CANCELLED':
      return { icon: 'cross', tone: 'pale' };
  }
}

async function Drug({ prescription }: Readonly<{ prescription: Prescription }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  const { display, dosage, status, timesDispensed, refillsLeft, cancelReason, practitionerName, issuedAt, daysSupply } =
    prescription;
  // The first time isn't a refill
  const left = status === 'ACTIVE' && timesDispensed === 0 ? refillsLeft + 1 : refillsLeft;
  return (
    <Card>
      <div className={styles.drug}>
        <Star {...lookOf(prescription)} size={68} />
        <div>
          <h2>
            <bdi>{display}</bdi>
          </h2>
          <p className={status === 'CANCELLED' ? styles.gone : undefined}>
            <bdi>{dosage}</bdi>
          </p>
        </div>
      </div>
      <p className={styles.state}>{stateInWords(prescription, t)}</p>
      {status !== 'CANCELLED' && (
        <Refills used={timesDispensed} left={left} label={t('patient.prescriptions.stars', { left })} />
      )}
      {status === 'CANCELLED' && cancelReason && <p>{t('common.reason', { reason: cancelReason })}</p>}
      <div className={styles.origin}>
        <p>
          {practitionerName && (
            <>
              <bdi>{practitionerName}</bdi>
              {t('common.comma')}
            </>
          )}
          {times.day(issuedAt)}
        </p>
        <p>{t('patient.prescriptions.days', { days: daysSupply })}</p>
      </div>
    </Card>
  );
}
