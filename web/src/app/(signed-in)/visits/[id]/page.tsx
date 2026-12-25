import Link from 'next/link';
import type { ReactNode } from 'react';
import button from '@/components/button.module.css';
import { Icon, type IconName } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, Star, type Tone } from '@/components/star';
import type { Answer } from '@/lib/answer';
import { clock, figures } from '@/lib/clock';
import { named } from '@/lib/terms';
import { unitInWords } from '@/lib/units';
import { visitRecord } from '@/lib/visits';
import { allWords, titled } from '@/lib/words';
import { cancelPrescription, cancelTest, cancelVisit } from '../actions';
import { Diagnose, Finish, Measure, OrderTest, Resolve, WithReason } from './forms';
import { Prescribe } from './prescribe';
import styles from './visit.module.css';

export const generateMetadata = () => titled('visit');

/** Where a practitioner writes down a visit while it goes on. Afterwards it can only be read. */
export default async function Visit({ params }: PageProps<'/visits/[id]'>) {
  const { id } = await params;
  const answer = await visitRecord(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const [t, times, say] = await Promise.all([allWords(), clock(), figures()]);
  const { encounter, patientName, observations, conditions, labOrders, prescriptions } = answer.data;
  const { type, status, startedAt, reason, cancelReason } = encounter;
  const isOpen = status === 'IN_PROGRESS';
  const name = patientName ?? t('common.nameMissing');
  const officialName = (display: string) => named(display, (term) => t(`terms.${term}`));
  return (
    <>
      <div className={styles.top}>
        <NameStar name={name} tone="saffron" size={88} />
        <div className={styles.about}>
          <h1>{name}</h1>
          <p>
            {t('doctor.visit.about', {
              type: t(`visitType.${type}`),
              when: t('common.at', { day: times.day(startedAt), time: times.time(startedAt) }),
              status: t(`visitStatus.${status}`),
            })}
          </p>
          {reason && <p>{t('common.reason', { reason })}</p>}
          {cancelReason && <p>{t('doctor.visit.cancelled', { reason: cancelReason })}</p>}
        </div>
        <div className={styles.steps}>
          <Link className={styles.record} href={`/records/${encounter.patientId}`}>
            {t('doctor.visit.record')}
          </Link>
          {isOpen && (
            // Down to where it says what follows, because there is no way back
            <a className={styles.finish} href="#finish">
              <Icon name="check" />
              {t('doctor.visit.finish')}
            </a>
          )}
        </div>
      </div>
      <div className={styles.parts}>
        <Part
          title={t('doctor.measure.title')}
          icon="heart"
          tone="cobalt"
          answer={observations}
          none={t('doctor.measure.none')}
          form={isOpen && <Measure id={id} />}
        >
          {(one) => (
            <li key={one.id}>
              <strong className={styles.what}>{officialName(one.display)}</strong>
              <bdi className={styles.value} dir="ltr">
                <strong>{say(one.value)}</strong> {unitInWords(one.unit)}
              </bdi>
            </li>
          )}
        </Part>
        <Part
          title={t('record.diagnoses')}
          icon="book"
          tone="emerald"
          answer={conditions}
          none={t('doctor.diagnose.none')}
          form={isOpen && <Diagnose id={id} />}
        >
          {(one) => (
            <li key={one.id}>
              <span className={styles.what}>
                <strong>
                  <bdi>{one.display}</bdi>
                </strong>
                {one.onsetDate && <small>{t('doctor.diagnose.since', { date: times.dateOnly(one.onsetDate) })}</small>}
              </span>
              <span className={styles.state}>{t(`conditionStatus.${one.clinicalStatus}`)}</span>
              {one.clinicalStatus !== 'RESOLVED' && <Resolve id={one.id} about={one.display} />}
            </li>
          )}
        </Part>
        <Part
          title={t('doctor.order.title')}
          icon="flask"
          tone="red"
          answer={labOrders}
          none={t('doctor.order.none')}
          form={isOpen && <OrderTest id={id} />}
        >
          {(one) => (
            <li key={one.id}>
              <span className={styles.what}>
                <strong>
                  <bdi>{officialName(one.display)}</bdi>
                </strong>
                <small>
                  {t(`priority.${one.priority}`)}. {t(`labStatus.${one.status}`)}
                </small>
                {one.cancelReason && <small dir="auto">{one.cancelReason}</small>}
              </span>
              {one.status === 'RESULTED' && (
                <Link
                  className={button.quiet}
                  href={`/results/${one.id}`}
                  aria-label={t('common.of', { name: t('doctor.order.values'), value: officialName(one.display) })}
                >
                  {t('doctor.order.values')}
                </Link>
              )}
              {one.status === 'ORDERED' && (
                <WithReason
                  action={cancelTest.bind(null, one.id)}
                  open={t('doctor.order.cancel')}
                  about={officialName(one.display)}
                  question={t('doctor.order.why')}
                  submit={t('doctor.order.submit')}
                />
              )}
            </li>
          )}
        </Part>
        <Part
          title={t('doctor.drug.title')}
          icon="pill"
          tone="saffron"
          answer={prescriptions}
          none={t('doctor.drug.none')}
          form={isOpen && <Prescribe id={id} />}
        >
          {(one) => (
            <li key={one.id}>
              <span className={styles.what}>
                <strong>
                  <bdi>{one.display}</bdi>
                </strong>
                <small>
                  <bdi>{one.dosage}</bdi>.{' '}
                  {t('doctor.drug.supply', { quantity: one.quantity, days: one.daysSupply, refills: one.refills })}
                </small>
                {one.overrideReason && <small>{t('doctor.drug.inSpite', { reason: one.overrideReason })}</small>}
                {one.cancelReason && <small>{t('doctor.drug.cancelled', { reason: one.cancelReason })}</small>}
              </span>
              {one.status === 'ACTIVE' && (
                <WithReason
                  action={cancelPrescription.bind(null, one.id)}
                  isGrave
                  open={t('doctor.drug.stop')}
                  about={one.display}
                  question={t('doctor.drug.why')}
                  submit={t('doctor.drug.submit')}
                />
              )}
            </li>
          )}
        </Part>
      </div>
      {isOpen && (
        <div className={styles.end} id="finish">
          <p>{t('doctor.visit.last')}</p>
          <WithReason
            action={cancelVisit.bind(null, id)}
            open={t('doctor.visit.never')}
            question={t('doctor.visit.neverWhy')}
            submit={t('doctor.visit.neverSubmit')}
          />
          <Finish id={id} />
        </div>
      )}
    </>
  );
}

function Part<T>({
  title,
  icon,
  tone,
  answer,
  none,
  form,
  children,
}: Readonly<{
  title: string;
  icon: IconName;
  tone: Tone;
  answer: Answer<T[]>;
  none: string;
  form: ReactNode;
  children: (one: T) => ReactNode;
}>) {
  return (
    <section className={styles.part} aria-label={title}>
      <div className={styles.title}>
        <Star icon={icon} tone={tone} size={56} />
        <h2>{title}</h2>
      </div>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.length === 0 && !form && <p className={styles.none}>{none}</p>}
      {answer.ok && answer.data.length > 0 && <ul>{answer.data.map(children)}</ul>}
      {form}
    </section>
  );
}
