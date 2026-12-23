/**
 * Days and times as the clinic's clock shows them. Services send UTC, and a patient may be
 * travelling: an appointment at 9:00 is at 9:00 where the clinic is.
 */
export interface ClinicTimes {
  /** "9:30" */
  time(instant: string): string;
  /** "Thursday 24 December", and the year when it isn't this one */
  day(instant: string): string;
  /** "2026-12-24", the day at the clinic */
  isoDay(instant: string | Date): string;
}

export function clinicTimes(timeZone: string, now = new Date()): ClinicTimes {
  const time = new Intl.DateTimeFormat('en-GB', { timeZone, hour: 'numeric', minute: '2-digit' });
  const day = new Intl.DateTimeFormat('en-GB', { timeZone, weekday: 'long', day: 'numeric', month: 'long' });
  // Sweden writes dates the ISO way.
  const iso = new Intl.DateTimeFormat('sv-SE', { timeZone, dateStyle: 'short' });
  const thisYear = iso.format(now).slice(0, 4);
  return {
    time: (instant) => time.format(new Date(instant)),
    day: (instant) => {
      const date = new Date(instant);
      const year = iso.format(date).slice(0, 4);
      return year === thisYear ? day.format(date) : `${day.format(date)} ${year}`;
    },
    isoDay: (instant) => iso.format(new Date(instant)),
  };
}

const ISO_DAY = /^\d{4}-\d{2}-\d{2}$/;

/** A day from the address bar, or null when it isn't one. */
export function parseDay(text: unknown): string | null {
  if (typeof text !== 'string' || !ISO_DAY.test(text)) {
    return null;
  }
  const date = new Date(`${text}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(text) ? text : null;
}

/** Counts in calendar days, which daylight saving can't shorten. */
export function plusDays(day: string, days: number): string {
  const date = new Date(`${day}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

/** A calendar day for a heading: "Thu 24 Dec". */
export function shortDay(day: string): string {
  return new Intl.DateTimeFormat('en-GB', {
    timeZone: 'UTC',
    weekday: 'short',
    day: 'numeric',
    month: 'short',
  }).format(new Date(`${day}T00:00:00Z`));
}
