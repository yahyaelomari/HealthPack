import type { ReactNode } from 'react';
import type { Listed } from '@/lib/appointments';
import { clock } from '@/lib/clock';
import { named } from '@/lib/terms';
import { capital } from '@/lib/times';
import { allWords } from '@/lib/words';
import styles from './appointment-slip.module.css';
import type { IconName } from './icon';
import { DayStar, Star, type Tone } from './star';
import { Wall } from './wall';

const LOOK: Record<Listed['status'], { icon: IconName; tone: Tone; edge?: Tone; day: Tone }> = {
  REQUESTED: { icon: 'question', tone: 'white', edge: 'cobalt', day: 'saffron' },
  CONFIRMED: { icon: 'check', tone: 'emerald', day: 'cobalt' },
  CANCELLED: { icon: 'cross', tone: 'white', edge: 'pale', day: 'pale' },
  COMPLETED: { icon: 'check', tone: 'pale', day: 'pale' },
};

/** One appointment, with its day as a tile. */
export async function AppointmentSlip({ appointment, children }: Readonly<{ appointment: Listed; children?: ReactNode }>) {
  const times = await clock();
  const { number, shortMonth } = times.pieces(times.isoDay(appointment.slotStart));
  return (
    <article className={styles.slip}>
      <DayStar number={number} month={shortMonth} tone={LOOK[appointment.status].day} />
      <div className={styles.body}>
        <About appointment={appointment} />
      </div>
      <div className={styles.end}>
        <AppointmentStatus appointment={appointment} />
        {children && <div className={styles.actions}>{children}</div>}
      </div>
    </article>
  );
}

/** One appointment that a page is about, with its day on a wall of tiles. `lead` stands above it. */
export async function AppointmentPoster({
  appointment,
  lead,
  children,
}: Readonly<{ appointment: Listed; lead?: string; children?: ReactNode }>) {
  const times = await clock();
  const { number, month } = times.pieces(times.isoDay(appointment.slotStart));
  return (
    <article className={styles.poster}>
      <Wall>
        <DayStar number={number} month={month} tone={LOOK[appointment.status].day} edge="white" size={236} />
      </Wall>
      <div className={styles.about}>
        {lead && <p className={styles.lead}>{lead}</p>}
        <About appointment={appointment} />
        <AppointmentStatus appointment={appointment} />
        {children && <div className={styles.actions}>{children}</div>}
      </div>
    </article>
  );
}

async function About({ appointment }: Readonly<{ appointment: Listed }>) {
  const { slotStart, slotEnd, practitionerName, reason, status } = appointment;
  const [t, times] = await Promise.all([allWords(), clock()]);
  return (
    <>
      <h2 className={status === 'CANCELLED' ? styles.gone : undefined}>
        <time dateTime={slotStart}>
          {capital(t('common.at', { day: times.day(slotStart), time: times.time(slotStart) }))}
        </time>
      </h2>
      <p>
        <bdi>{practitionerName ?? t('common.nameMissing')}</bdi>
      </p>
      <p className={styles.small}>{capital(t('common.until', { time: times.time(slotEnd) }))}</p>
      {reason && (
        <p className={styles.small} dir="auto">
          {reason}
        </p>
      )}
    </>
  );
}

async function AppointmentStatus({ appointment: { status, cancelReason } }: Readonly<{ appointment: Listed }>) {
  const t = await allWords();
  const { icon, tone, edge } = LOOK[status];
  return (
    <div className={styles.status}>
      <Star icon={icon} tone={tone} edge={edge} size={34} />
      <p>
        {t(`appointmentStatus.${status}`)}
        {cancelReason && <small dir="auto">{named(cancelReason, (term) => t(`terms.${term}`))}</small>}
      </p>
    </div>
  );
}
