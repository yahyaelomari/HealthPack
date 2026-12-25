// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { expect, it } from 'vitest';
import { fireEvent, render, screen } from '../../test/react';
import { type Point, ValueChart } from './value-chart';

const DAY = 86_400_000;
const point = (id: string, day: number, value: number, outside = false): Point => ({
  id,
  time: day * DAY,
  value,
  text: String(value),
  day: `Day ${day}`,
  axisDay: `D${day}`,
  words: outside ? 'Above normal' : 'Normal',
  tone: outside ? 'saffron' : 'emerald',
});
const POINTS = [point('a', 0, 4.1), point('b', 5, 4.4), point('c', 10, 6.9, true)];

const chart = (low: number | null = 3.5, high: number | null = 5.1) =>
  render(<ValueChart name="Potassium" unit="mmol/L" points={POINTS} low={low} high={high} />);

it('tells the newest value first, and any other one with the arrow keys', async () => {
  chart();
  const reader = screen.getByRole('slider', { name: 'Potassium over time' });
  expect(reader).toHaveAttribute('aria-valuetext', '6.9 mmol/L, Above normal, Day 10');

  await userEvent.tab();
  await userEvent.keyboard('{ArrowLeft}');
  expect(reader).toHaveAttribute('aria-valuetext', '4.4 mmol/L, Normal, Day 5');
  await userEvent.keyboard('{ArrowLeft}{ArrowLeft}{ArrowLeft}');
  expect(reader).toHaveAttribute('aria-valuenow', '1');

  await userEvent.tab();
  expect(reader).toHaveAttribute('aria-valuenow', '3');
});

it('tells the value next to the pointer, and the newest one again when it is gone', () => {
  const { container } = chart();
  const picture = container.querySelector('svg')!;
  fireEvent.pointerMove(picture, { clientX: 60 });
  expect(screen.getByText('4.1 mmol/L')).toBeInTheDocument();
  fireEvent.pointerLeave(picture);
  expect(screen.getByText('6.9 mmol/L')).toBeInTheDocument();
});

it('shows the normal range, down to the axis when it has no lower limit', () => {
  const endOfRange = (low: number | null, high: number | null) => {
    const { container, unmount } = chart(low, high);
    const range = container.querySelector('rect');
    const axis = Math.max(...[...container.querySelectorAll('g line')].map((line) => Number(line.getAttribute('y1'))));
    const end = range && Number(range.getAttribute('y')) + Number(range.getAttribute('height'));
    unmount();
    return end === null ? 'no range' : end === axis ? 'at the axis' : end < axis ? 'above the axis' : 'below the axis';
  };
  expect(endOfRange(3.5, 5.1)).toBe('above the axis');
  expect(endOfRange(null, 5.1)).toBe('at the axis');
  expect(endOfRange(null, null)).toBe('no range');
});
