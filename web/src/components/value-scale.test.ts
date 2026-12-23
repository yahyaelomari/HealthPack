import { expect, it } from 'vitest';
import { scaleFor } from './value-scale';

const FRAME = { left: 50, right: 450, top: 10, bottom: 210 };

it('puts the first value at the left, the last one at the right, and higher values higher', () => {
  const scale = scaleFor([1000, 3000, 2000], [3.5, 5.1, 6.9], FRAME);
  expect([scale.x(1000), scale.x(2000), scale.x(3000)]).toEqual([50, 250, 450]);
  expect(scale.y(6.9)).toBeLessThan(scale.y(3.5));
});

it.each([
  { numbers: [3.5, 5.1, 6.9], ticks: [3, 4, 5, 6, 7] },
  { numbers: [0.7, 1.3], ticks: [0.6, 0.8, 1, 1.2, 1.4] },
  { numbers: [120, 158], ticks: [120, 130, 140, 150, 160] },
  { numbers: [140, 140], ticks: [100, 150] },
  { numbers: [0, 0], ticks: [0, 0.25] },
])('draws lines at round numbers around $numbers', ({ numbers, ticks }) => {
  const scale = scaleFor([1, 2], numbers, FRAME);
  expect(scale.ticks).toEqual(ticks);
  for (const number of numbers) {
    expect(scale.y(number)).toBeGreaterThanOrEqual(FRAME.top);
    expect(scale.y(number)).toBeLessThanOrEqual(FRAME.bottom);
  }
});

it('puts values of a single moment in the middle', () => {
  expect(scaleFor([5, 5], [1, 2], FRAME).x(5)).toBe(250);
});
