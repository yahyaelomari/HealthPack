import Link from 'next/link';
import type { ReactNode } from 'react';
import button from '@/components/button.module.css';
import { Card, Columns } from '@/components/card';
import { Icon, type IconName } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { RangeScale } from '@/components/range-scale';
import { DayStar, NameStar, Star, type Tone } from '@/components/star';
import type { Answer } from '@/lib/answer';
import { clock, figures } from '@/lib/clock';
import { answerTo, chat } from '@/lib/gateway';
import { countWaiting } from '@/lib/lab';
import { flagInWords, isCritical, isOutside, lookOfFlag } from '@/lib/lab-words';
import { dayOf, type Visit } from '@/lib/practice';
import { type LabValue, recordOf } from '@/lib/record';
import { named } from '@/lib/terms';
import { ageOn, capital, parseDay, plusDays } from '@/lib/times';
import { unitInWords } from '@/lib/units';
import { allWords, words } from '@/lib/words';
import styles from './practitioner-day.module.css';
import { VisitAction } from './visit-actions';

type State = 'toConfirm' | 'confirmed' | 'next' | 'now' | 'notFinished' | 'done' | 'cancelled';

const LOOK: Record<State, { icon: IconName; tone: Tone; edge?: Tone }> = {
  toConfirm: { icon: 'question', tone: 'white', edge: 'cobalt' },
  confirmed: { icon: 'check', tone: 'emerald' },
  next: { icon: 'forward', tone: 'saffron' },
  now: { icon: 'stethoscope', tone: 'saffron' },
  notFinished: { icon: 'attention', tone: 'white', edge: 'red' },
  done: { icon: 'check', tone: 'pale' },
  cancelled: { icon: 'cross', tone: 'white', edge: 'pale' },
};

export async function PractitionerDay({ practitionerId, day }: Readonly<{ practitionerId: string; day: unknown }>) {
  const times = await clock();
  const rightNow = new Date();
  const today = times.isoDay(rightNow);
  const shown = parseDay(day) ?? today;
  const [t, visits, tests, messages] = await Promise.all([
    words('doctor.day'),
    dayOf(practitionerId, shown),
    countWaiting(),
    unreadMessages(),
  ]);
  const now = rightNow.getTime();
  const all = visits.ok ? visits.data : [];
  const next = shown === today ? all.find((one) => one.status === 'CONFIRMED' && Date.parse(one.slotEnd) > now) : undefined;
  const states = new Map(all.map((one) => [one.id, stateOf(one, one === next, now)]));
  const open = all.filter(({ id }) => states.get(id) === 'notFinished');
  return (
    <>
      <PageHead title={capital(times.day(times.startOf(shown)))}>
        <nav className={styles.days} aria-label={t('days')}>
          <Link className={button.quiet} href={`/today?day=${plusDays(shown, -1)}`}>
            <Icon name="back" />
            {t('before')}
          </Link>
          {shown !== today && (
            <Link className={button.quiet} href="/today">
              {t('today')}
            </Link>
          )}
          <Link className={button.quiet} href={`/today?day=${plusDays(shown, 1)}`}>
            {t('after')}
            <Icon name="forward" />
          </Link>
        </nav>
      </PageHead>
      <Columns
        main={
          <>
            {!visits.ok && <ProblemNote problem={visits.problem} />}
            {visits.ok && (
              <Card tight>
                {all.length === 0 && <p className={styles.none}>{t('none')}</p>}
                {all.length > 0 && (
                  <ol className={styles.day} aria-label={t('list')}>
                    {all.map((one) => (
                      <Appointment key={one.id} visit={one} state={states.get(one.id) ?? 'confirmed'} />
                    ))}
                  </ol>
                )}
              </Card>
            )}
          </>
        }
        aside={
          <>
            {next && <Next visit={next} hasBegun={states.get(next.id) === 'now'} today={today} />}
            <nav className={styles.shortcuts} aria-label={t('shortcuts')}>
              {tests.ok && (
                <Shortcut href="/laboratory" number={tests.data} tone="cobalt">
                  {t('tests', { count: tests.data })}
                </Shortcut>
              )}
              {messages.ok && (
                <Shortcut href="/chat" number={messages.data} tone="emerald">
                  {t('messages', { count: messages.data })}
                </Shortcut>
              )}
              {open[0] && (
                <Shortcut href={visitOf(open[0])} number={open.length} tone="red">
                  {t('open', { count: open.length })}
                </Shortcut>
              )}
            </nav>
          </>
        }
      />
    </>
  );
}

/** In everybody's chats with this practitioner. A hundred of them are more than anyone can keep up with. */
async function unreadMessages(): Promise<Answer<number>> {
  const answer = await answerTo(chat().GET('/api/v1/chat/rooms', { params: { query: { size: 100 } } }));
  return answer.ok ? { ok: true, data: answer.data.content.reduce((sum, { unread }) => sum + unread, 0) } : answer;
}

/** Leads to the visit when there is one already. */
const visitOf = ({ id }: Visit) => `/visits/new?appointment=${id}`;

/** A requested appointment waits for a yes, and a confirmed one can be done once it has begun. */
function stateOf({ status, slotStart }: Visit, isNext: boolean, now: number): State {
  switch (status) {
    case 'REQUESTED':
      return 'toConfirm';
    case 'CANCELLED':
      return 'cancelled';
    case 'COMPLETED':
      return 'done';
    case 'CONFIRMED':
      if (Date.parse(slotStart) <= now) {
        return isNext ? 'now' : 'notFinished';
      }
      return isNext ? 'next' : 'confirmed';
  }
}

async function Appointment({ visit, state }: Readonly<{ visit: Visit; state: State }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  const { id, slotStart, reason, cancelReason } = visit;
  const time = times.time(slotStart);
  const name = visit.patientName ?? t('common.nameMissing');
  const about = t('doctor.day.about', { time, name });
  const label: Record<Exclude<State, 'toConfirm'>, string> = {
    confirmed: t('appointmentStatus.CONFIRMED'),
    next: t('doctor.day.next'),
    now: t('doctor.day.now'),
    notFinished: t('doctor.day.notFinished'),
    done: t('appointmentStatus.COMPLETED'),
    cancelled: t('appointmentStatus.CANCELLED'),
  };
  return (
    <li data-state={state}>
      <Star {...LOOK[state]} />
      <time dateTime={slotStart}>{time}</time>
      <div className={styles.whom}>
        <strong>
          <bdi>{name}</bdi>
        </strong>
        {reason && <bdi>{reason}</bdi>}
      </div>
      <div className={styles.state}>
        {state === 'toConfirm' ? (
          <VisitAction id={id} step="confirm" about={about} />
        ) : (
          <p>
            {label[state]}
            {cancelReason && <small dir="auto">{named(cancelReason, (term) => t(`terms.${term}`))}</small>}
          </p>
        )}
        {(state === 'now' || state === 'notFinished') && (
          <>
            <Link
              className={button.main}
              href={visitOf(visit)}
              aria-label={t('common.of', { name: t('doctor.day.visit'), value: about })}
            >
              {t('doctor.day.visit')}
            </Link>
            <VisitAction id={id} step="complete" about={about} />
          </>
        )}
      </div>
    </li>
  );
}

/** Whom the practitioner sees next, with what stands out in the record. */
async function Next({ visit, hasBegun, today }: Readonly<{ visit: Visit; hasBegun: boolean; today: string }>) {
  const { patientId, slotStart, reason } = visit;
  const [t, times, record] = await Promise.all([allWords(), clock(), recordOf(patientId)]);
  const name = visit.patientName ?? t('common.nameMissing');
  const time = times.time(slotStart);
  const birthDate = record.ok ? record.data.birthDate : null;
  const age = birthDate && t('age.years', { years: ageOn(today, birthDate) });
  const values = record.ok && record.data.labValues.ok ? record.data.labValues.data : null;
  const outside = (values ?? [])
    .filter(({ flag }) => isOutside(flag))
    .toSorted((a, b) => Number(isCritical(b.flag)) - Number(isCritical(a.flag)));
  const more = outside.length - MOST_VALUES;
  return (
    <section className={styles.next} aria-labelledby="next">
      <div className={styles.who}>
        <NameStar name={name} tone="saffron" size={76} />
        <div>
          <p className={styles.when}>
            {hasBegun ? t('doctor.day.nowSince', { time }) : t('doctor.day.nextAt', { time })}
          </p>
          <h2 id="next">{name}</h2>
          <p className={styles.about}>
            {reason && <bdi>{reason}</bdi>}
            {reason && age && t('common.comma')}
            {age}
          </p>
        </div>
      </div>
      {outside.length > 0 && (
        <ul className={styles.values}>
          {outside.slice(0, MOST_VALUES).map((value) => (
            <Value key={value.code} value={value} />
          ))}
          {more > 0 && <li>{t('doctor.day.moreValues', { count: more })}</li>}
        </ul>
      )}
      {values === null && <p>{t('doctor.day.noValues')}</p>}
      <div className={styles.steps}>
        <Link className={styles.start} href={visitOf(visit)}>
          {t('doctor.day.start')}
        </Link>
        <Link className={styles.open} href={`/records/${patientId}`}>
          {t('doctor.day.record')}
        </Link>
      </div>
    </section>
  );
}

const MOST_VALUES = 2;

async function Value({ value }: Readonly<{ value: LabValue }>) {
  const [t, say, times] = await Promise.all([allWords(), figures(), clock()]);
  const { icon, tone } = lookOfFlag(value.flag);
  const { referenceLow: low, referenceHigh: high } = value;
  return (
    <li>
      <p className={styles.measured}>
        <span>{named(value.display, (term) => t(`terms.${term}`))}</span>
        <bdi dir="ltr">
          {say(value.value)} {unitInWords(value.unit)}
        </bdi>
      </p>
      <RangeScale
        value={Number(value.value)}
        low={low === null ? null : Number(low)}
        high={high === null ? null : Number(high)}
        tone={tone}
        lowText={low === null ? null : say(low)}
        highText={high === null ? null : say(high)}
      />
      <p className={styles.meaning}>
        <Star icon={icon} tone={tone} size={26} />
        {flagInWords(value.flag, t)}
        <time dateTime={value.measuredAt}>{times.dateOnly(times.isoDay(value.measuredAt))}</time>
      </p>
    </li>
  );
}

/** Something else that waits, with how much of it on a tile. */
function Shortcut({
  href,
  number,
  tone,
  children,
}: Readonly<{ href: string; number: number; tone: Tone; children: ReactNode }>) {
  return (
    <Link className={styles.shortcut} href={href}>
      <DayStar number={String(number)} tone={tone} size={68} />
      <span>
        <span className={styles.spoken}>{number} </span>
        {children}
      </span>
    </Link>
  );
}
