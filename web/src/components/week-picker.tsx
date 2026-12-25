import Link from 'next/link';
import type { Problem } from '@/lib/answer';
import { freeWeek, type Practitioner, type Slot } from '@/lib/appointments';
import { clock } from '@/lib/clock';
import { parseDay, plusDays } from '@/lib/times';
import { words } from '@/lib/words';
import button from './button.module.css';
import { ProblemNote } from './problem-note';
import { SlotPicker } from './slot-picker';
import styles from './week-picker.module.css';

const WEEK = 7;

interface Props {
  practitioner: Practitioner;
  /** From the address bar, so it can be anything */
  from: unknown;
  hrefFor: (day: string) => string;
  finish: (practitionerId: string, slot: Slot, form: FormData) => Promise<Problem | undefined>;
  finishLabel: string;
  asksForReason: boolean;
}

/** One week of a practitioner's free times, with the way to the weeks around it. */
export async function WeekPicker({ practitioner, from, hrefFor, finish, finishLabel, asksForReason }: Props) {
  const [t, times] = await Promise.all([words('weeks'), clock()]);
  const { shortDay } = times;
  const today = times.isoDay(new Date());
  const asked = parseDay(from) ?? today;
  const first = asked < today ? today : asked;
  const week = await freeWeek(practitioner.id, first, times);
  const before = plusDays(first, -WEEK);

  return (
    <div className={styles.week}>
      <nav className={styles.weeks} aria-label={t('label')}>
        {first > today && (
          <Link className={button.quiet} href={hrefFor(before < today ? today : before)}>
            {t('earlier')}
          </Link>
        )}
        <h2>
          {t('range', { from: shortDay(first), until: shortDay(plusDays(first, WEEK - 1)) })}
        </h2>
        <Link className={button.quiet} href={hrefFor(plusDays(first, WEEK))}>
          {t('later')}
        </Link>
      </nav>
      {week.ok ? (
        <>
          {week.data.nextFree && (
            <p>
              {t('full')}{' '}
              <Link href={hrefFor(week.data.nextFree)}>{t('next', { day: shortDay(week.data.nextFree) })}</Link>
            </p>
          )}
          <SlotPicker
            // A week of its own state each: what was picked in one must not stay open in the next
            key={first}
            practitionerId={practitioner.id}
            practitionerName={practitioner.fullName}
            days={week.data.days.map(({ day, slots }) => ({
              name: shortDay(day),
              slots: slots.map(({ start, end }) => ({ start, end, time: times.time(start) })),
            }))}
            finish={finish}
            finishLabel={finishLabel}
            asksForReason={asksForReason}
          />
        </>
      ) : (
        <ProblemNote problem={week.problem} />
      )}
    </div>
  );
}
