import { describe, expect, it } from 'vitest';
import { ageOn, capital, clinicTimes, parseDay, plusDays } from './times';

describe('times at the clinic', () => {
  const paris = clinicTimes('Europe/Paris', 'en-GB', new Date('2026-12-23T12:00:00Z'));

  it('are shown on its clock, in winter and in summer', () => {
    expect(paris.time('2026-12-24T08:30:00Z')).toBe('9:30');
    expect(paris.time('2026-07-01T08:30:00Z')).toBe('10:30');
    expect(paris.day('2026-12-24T08:30:00Z')).toBe('Thursday 24 December');
    expect(paris.day('2027-01-04T08:30:00Z')).toBe('Monday 4 January 2027');
  });

  it('belong to the day it is there', () => {
    expect(paris.isoDay('2026-12-24T23:30:00Z')).toBe('2026-12-25');
    expect(clinicTimes('America/New_York', 'en-GB').isoDay('2026-12-25T02:00:00Z')).toBe('2026-12-24');
  });
});

describe('the start of a day at the clinic', () => {
  it.each([
    ['Europe/Paris', '2026-12-24', '2026-12-23T23:00:00.000Z'],
    ['Europe/Paris', '2026-07-01', '2026-06-30T22:00:00.000Z'],
    // The days on which the clock changes, and the days after
    ['Europe/Paris', '2027-03-28', '2027-03-27T23:00:00.000Z'],
    ['Europe/Paris', '2027-03-29', '2027-03-28T22:00:00.000Z'],
    ['Europe/Paris', '2026-10-25', '2026-10-24T22:00:00.000Z'],
    ['Europe/Paris', '2026-10-26', '2026-10-25T23:00:00.000Z'],
    ['America/New_York', '2026-03-08', '2026-03-08T05:00:00.000Z'],
    ['America/New_York', '2026-03-09', '2026-03-09T04:00:00.000Z'],
    ['Asia/Kolkata', '2026-01-01', '2025-12-31T18:30:00.000Z'],
  ])('%s, %s', (zone, day, moment) => {
    expect(clinicTimes(zone, 'en-GB').startOf(day)).toBe(moment);
  });
});

describe('calendar days', () => {
  it('are counted across the change to summer time and the end of a year', () => {
    expect(plusDays('2027-03-27', 2)).toBe('2027-03-29');
    expect(plusDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(plusDays('2027-01-01', -7)).toBe('2026-12-25');
  });

  it.each(['2026-02-30', '24-12-2026', '2026-12-24T00:00', '', undefined, ['2026-12-24']])(
    'are not made out of %j',
    (text) => {
      expect(parseDay(text)).toBeNull();
    },
  );

  it.each([
    ['2026-05-16', 35],
    ['2026-05-17', 36],
    ['1991-05-17', 1],
    ['1991-05-16', 0],
  ])('tell on %s how old somebody is who was born on 17 May 1990: %i', (day, age) => {
    expect(ageOn(day, '1990-05-17')).toBe(age);
  });

  it('are read when they exist', () => {
    expect(parseDay('2028-02-29')).toBe('2028-02-29');
  });
});

describe('days in the language of the reader', () => {
  const now = new Date('2026-12-23T12:00:00Z');
  const said = (locale: string) => {
    const times = clinicTimes('Africa/Casablanca', locale, now);
    const { number, month } = times.pieces('2026-12-24');
    return [times.day('2026-12-24T08:30:00Z'), times.shortDay('2026-12-24'), times.dateOnly('2025-08-10'), number, month];
  };

  it.each([
    ['en-GB', ['Thursday 24 December', 'Thu 24 Dec', '10 Aug 2025', '24', 'December']],
    ['fr-FR', ['jeudi 24 décembre', 'jeu. 24 déc.', '10 août 2025', '24', 'décembre']],
    // The months of Morocco, and the digits that are written there
    ['ar-MA-u-nu-latn', ['الخميس، 24 دجنبر', 'الخميس، 24 دجنبر', '10 غشت 2025', '24', 'دجنبر']],
  ])('%s', (locale, words) => expect(said(locale)).toEqual(words));

  it('begin a line with a capital letter', () => {
    expect(capital('jeudi 24 décembre')).toBe('Jeudi 24 décembre');
    expect(capital('الخميس')).toBe('الخميس');
  });
});
