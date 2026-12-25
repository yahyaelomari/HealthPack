import { expect, it } from 'vitest';
import { isComplete, linesOf, type Period, spanOf } from './periods';

let key = 0;
const period = (from: string, to: string): Period => ({ key: key++, day: 'MONDAY', from, to, slotMinutes: 30 });
/** The widths in minutes, and the hours that are in between. */
const drawn = (periods: Period[], span = spanOf(periods)) =>
  linesOf(periods, span).map((line) =>
    line.map((piece) => (piece.period ? `${piece.period.from} ${piece.width * 5}` : piece.width * 5)),
  );

it('is complete with both times and whole minutes that the service takes', () => {
  const morning = period('09:00', '12:00');
  expect(isComplete(morning)).toBe(true);
  expect(isComplete({ ...morning, to: '' })).toBe(false);
  expect([0, 4, 12.5, 241, Number.NaN].filter((slotMinutes) => isComplete({ ...morning, slotMinutes }))).toEqual([]);
});

it('shows the usual day, and more when somebody works longer', () => {
  expect(spanOf([])).toEqual({ from: 8, until: 18 });
  expect(spanOf([period('06:30', '20:15')])).toEqual({ from: 6, until: 21 });
  expect(spanOf([period('22:00', '23:59')])).toEqual({ from: 8, until: 24 });
});

it('draws hours as wide as they are long, from morning to evening', () => {
  expect(drawn([period('14:00', '17:00'), period('09:00', '12:00')])).toEqual([
    [60, '09:00 180', 120, '14:00 180', 60],
  ]);
  expect(drawn([])).toEqual([]);
});

it('gives hours that overlap a line each, so that both can be pressed', () => {
  expect(drawn([period('09:00', '12:00'), period('11:00', '13:00')])).toEqual([
    [60, '09:00 180', 360],
    [180, '11:00 120', 300],
  ]);
});

it('still shows hours that make no sense or are not finished', () => {
  expect(drawn([period('12:00', '09:00')])).toEqual([[240, '12:00 45', 315]]);
  expect(drawn([period('', '')])).toEqual([[' 45', 555]]);
});
