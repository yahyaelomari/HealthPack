/**
 * Days and times as the clinic's clock shows them, in the reader's language. Services send UTC, and a patient may be
 * travelling: an appointment at 9:00 is at 9:00 where the clinic is.
 */
export interface ClinicTimes {
  /** "9:30" */
  time(instant: string): string;
  /** "Thursday 24 December", and the year when it isn't this one */
  day(instant: string): string;
  /** "2026-12-24", the day at the clinic */
  isoDay(instant: string | Date): string;
  /** The moment a day begins at the clinic, as services expect it: "2026-12-23T23:00:00.000Z" */
  startOf(day: string): string;
  /** A calendar day for a heading: "Thu 24 Dec" */
  shortDay(day: string): string;
  /** A calendar day in a small place, always with its year: "10 Aug 2025" */
  dateOnly(day: string): string;
  /** A calendar day in pieces, for a star that shows it: "24", "December" and "Dec" */
  pieces(day: string): { number: string; month: string; shortMonth: string };
}

export function clinicTimes(timeZone: string, locale: string, now = new Date()): ClinicTimes {
  const at = (options: Intl.DateTimeFormatOptions, zone = timeZone) =>
    new Intl.DateTimeFormat(locale, { timeZone: zone, ...options });
  const time = at({ hour: 'numeric', minute: '2-digit' });
  const day = at({ weekday: 'long', day: 'numeric', month: 'long' });
  const short = at({ weekday: 'short', day: 'numeric', month: 'short' }, 'UTC');
  const only = at({ day: 'numeric', month: 'short', year: 'numeric' }, 'UTC');
  const month = at({ month: 'long' }, 'UTC');
  const shortMonth = at({ month: 'short' }, 'UTC');
  // Sweden writes dates the ISO way.
  const iso = new Intl.DateTimeFormat('sv-SE', { timeZone, dateStyle: 'short' });
  const wallClock = new Intl.DateTimeFormat('sv-SE', { timeZone, dateStyle: 'short', timeStyle: 'medium' });
  /** How far the clinic's clock is ahead of UTC at a moment. */
  const ahead = (moment: number) => Date.parse(`${wallClock.format(moment).replace(' ', 'T')}Z`) - moment;
  const thisYear = iso.format(now).slice(0, 4);
  return {
    time: (instant) => time.format(new Date(instant)),
    day: (instant) => {
      const date = new Date(instant);
      const year = iso.format(date).slice(0, 4);
      return year === thisYear ? day.format(date) : `${day.format(date)} ${year}`;
    },
    isoDay: (instant) => iso.format(new Date(instant)),
    startOf: (text) => {
      const midnight = Date.parse(`${text}T00:00:00Z`);
      // Asked again at the result, because the clock may have been changed in the hours between
      return new Date(midnight - ahead(midnight - ahead(midnight))).toISOString();
    },
    shortDay: (text) => short.format(calendar(text)),
    dateOnly: (text) => only.format(calendar(text)),
    pieces: (text) => ({
      number: String(calendar(text).getUTCDate()),
      month: month.format(calendar(text)),
      shortMonth: shortMonth.format(calendar(text)),
    }),
  };
}

const calendar = (day: string) => new Date(`${day}T00:00:00Z`);

const ISO_DAY = /^\d{4}-\d{2}-\d{2}$/;

/** A day from the address bar, or null when it isn't one. */
export function parseDay(text: unknown): string | null {
  if (typeof text !== 'string' || !ISO_DAY.test(text)) {
    return null;
  }
  const date = calendar(text);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(text) ? text : null;
}

/** Counts in calendar days, which daylight saving can't shorten. */
export function plusDays(day: string, days: number): string {
  const date = calendar(day);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

/** How old somebody is on a day, in years. */
export function ageOn(day: string, birthDate: string): number {
  const calendarYears = Number(day.slice(0, 4)) - Number(birthDate.slice(0, 4));
  return day.slice(5) < birthDate.slice(5) ? calendarYears - 1 : calendarYears;
}

/** For the beginning of a line. French writes days and months small: "jeudi 24 décembre". */
export function capital(text: string): string {
  return text.charAt(0).toLocaleUpperCase() + text.slice(1);
}
