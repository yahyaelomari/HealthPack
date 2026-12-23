import Link from 'next/link';
import type { Problem } from '@/lib/answer';
import { freeWeek, type Practitioner, type Slot } from '@/lib/appointments';
import { type ClinicTimes, parseDay, plusDays, shortDay } from '@/lib/times';
import button from './button.module.css';
import { ProblemNote } from './problem-note';
import { SlotPicker } from './slot-picker';
import styles from './week-picker.module.css';

const WEEK = 7;

interface Props {
  practitioner: Practitioner;
  /** From the address bar, so it can be anything */
  from: unknown;
  times: ClinicTimes;
  hrefFor: (day: string) => string;
  finish: (practitionerId: string, slot: Slot, form: FormData) => Promise<Problem | undefined>;
  finishLabel: string;
  asksForReason: boolean;
}

/** One week of a practitioner's free times, with the way to the weeks around it. */
export async function WeekPicker({ practitioner, from, times, hrefFor, finish, finishLabel, asksForReason }: Props) {
  const today = times.isoDay(new Date());
  const asked = parseDay(from) ?? today;
  const first = asked < today ? today : asked;
  const week = await freeWeek(practitioner.id, first, times);
  const before = plusDays(first, -WEEK);

  return (
    <div className={styles.week}>
      <nav className={styles.weeks} aria-label="Weeks">
        {first > today && (
          <Link className={button.quiet} href={hrefFor(before < today ? today : before)}>
            Earlier
          </Link>
        )}
        <h2>
          {shortDay(first)} to {shortDay(plusDays(first, WEEK - 1))}
        </h2>
        <Link className={button.quiet} href={hrefFor(plusDays(first, WEEK))}>
          Later
        </Link>
      </nav>
      {week.ok ? (
        <>
          {week.data.nextFree && (
            <p>
              Nothing is free this week. <Link href={hrefFor(week.data.nextFree)}>Go to {shortDay(week.data.nextFree)}</Link>,
              the next day with a free time.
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
