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

/** Hours that begin so soon that a flow can wait for them, and leave time to book before. */
export function verySoon(): Hours {
  const begin = Date.now() + 2 * MINUTE;
  const from = clock(begin);
  // In the last minutes of a day there is no time left for an appointment
  return from < '23:50'
    ? { day: weekday(begin), from, until: '23:59', minutes: 5 }
    : { day: weekday(Date.now() + 15 * MINUTE), from: '00:00', until: '01:00', minutes: 5 };
}

/** The day of today at the clinic, as a date field wants it. */
export const today = () => new Intl.DateTimeFormat('sv-SE', { timeZone: zone }).format(Date.now());
