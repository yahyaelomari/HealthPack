import type { Hours } from './clinic';

/** The clinic's clock, as scripts/production.sh try sets it. */
const zone = 'Europe/Paris';
const MINUTE = 60_000;
const DAY = 24 * 60 * MINUTE;

const weekday = (at: number) => new Intl.DateTimeFormat('en-GB', { timeZone: zone, weekday: 'long' }).format(at);
const clock = (at: number) =>
  new Intl.DateTimeFormat('en-GB', { timeZone: zone, hour: '2-digit', minute: '2-digit' }).format(at);

/** Tomorrow morning, so that nobody has to hurry. */
export const tomorrow = (): Hours => ({ day: weekday(Date.now() + DAY), from: '09:00', until: '12:00', minutes: 30 });

/** As a date field wants it, and the address of a day. */
const date = (at: number) => new Intl.DateTimeFormat('sv-SE', { timeZone: zone }).format(at);

/** The day of today at the clinic. */
export const today = () => date(Date.now());

/** Hours that begin so soon that a flow can wait for them, and leave time to book before. And the date they are on. */
export function verySoon(): { hours: Hours; on: string } {
  const begin = Date.now() + 2 * MINUTE;
  const from = clock(begin);
  if (from < '23:50') {
    return { hours: { day: weekday(begin), from, until: '23:59', minutes: 5 }, on: date(begin) };
  }
  // In the last minutes of a day there is no time left for an appointment
  const tomorrow = begin + 15 * MINUTE;
  return { hours: { day: weekday(tomorrow), from: '00:00', until: '01:00', minutes: 5 }, on: date(tomorrow) };
}
