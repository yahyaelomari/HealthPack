import { describe, expect, it } from 'vitest';
import { clinicTimes, parseDay, plusDays, shortDay } from './times';

describe('times at the clinic', () => {
  const paris = clinicTimes('Europe/Paris', new Date('2026-12-23T12:00:00Z'));

  it('are shown on its clock, in winter and in summer', () => {
    expect(paris.time('2026-12-24T08:30:00Z')).toBe('9:30');
    expect(paris.time('2026-07-01T08:30:00Z')).toBe('10:30');
    expect(paris.day('2026-12-24T08:30:00Z')).toBe('Thursday 24 December');
    expect(paris.day('2027-01-04T08:30:00Z')).toBe('Monday 4 January 2027');
  });

  it('belong to the day it is there', () => {
    expect(paris.isoDay('2026-12-24T23:30:00Z')).toBe('2026-12-25');
    expect(clinicTimes('America/New_York').isoDay('2026-12-25T02:00:00Z')).toBe('2026-12-24');
  });
});

describe('calendar days', () => {
  it('are counted across the change to summer time and the end of a year', () => {
    expect(plusDays('2027-03-27', 2)).toBe('2027-03-29');
    expect(plusDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(plusDays('2027-01-01', -7)).toBe('2026-12-25');
    expect(shortDay('2026-12-24')).toBe('Thu 24 Dec');
  });

  it.each(['2026-02-30', '24-12-2026', '2026-12-24T00:00', '', undefined, ['2026-12-24']])(
    'are not made out of %j',
    (text) => {
      expect(parseDay(text)).toBeNull();
    },
  );

  it('are read when they exist', () => {
    expect(parseDay('2028-02-29')).toBe('2028-02-29');
  });
});
