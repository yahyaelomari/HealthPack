// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { render, screen } from '../../test/react';
import { RangeScale, scaleOf } from './range-scale';
import { Refills } from './refills';
import { DayStar, lettersOf, toneOf } from './star';

describe('the tile of a person', () => {
  it.each([
    ['Dr. Jamie Doe', 'JD'],
    ['Pat Jones', 'PJ'],
    ['Imane El Alaoui', 'IA'],
    ['Cher', 'C'],
    ['إيمان العلوي', 'إا'],
    ['', ''],
  ])('has the first letters of %s: %s', (name, letters) => expect(lettersOf(name)).toBe(letters));

  it('has the same colour everywhere', () => {
    expect(toneOf('bbbbbbbb-0001')).toBe(toneOf('bbbbbbbb-0001'));
    expect(new Set(['a', 'b', 'c', 'd', 'e'].map(toneOf)).size).toBe(5);
  });
});

it('the tile of a day is only a picture: the words next to it say the same', () => {
  const { container } = render(<DayStar number="29" month="Dec" tone="cobalt" />);

  expect(container.querySelector('svg')).toHaveAttribute('aria-hidden', 'true');
  expect(container).toHaveTextContent('29Dec');
});

it('refills are counted in stars, and said in words', () => {
  render(<Refills used={1} left={2} label="2 refills left" />);

  const stars = screen.getByRole('img', { name: '2 refills left' }).querySelectorAll('svg');
  expect(stars).toHaveLength(3);
});

describe('the scale of a value', () => {
  it.each([
    [6.6, 3.5, 5.1],
    [4.1, 3.5, 5.1],
    [1, 3.5, 5.1],
    [900, 3.5, 5.1],
    [6, null, 5.2],
    [50, 60, null],
    [0, 0, 0],
  ])('keeps %d and the range from %s to %s on it', (value, low, high) => {
    const at = scaleOf(value, low, high);
    const places = [value, low, high].filter((one) => one !== null).map(at);
    expect(Math.min(...places)).toBeGreaterThanOrEqual(20);
    expect(Math.max(...places)).toBeLessThanOrEqual(380);
  });

  it('puts a value outside the range on the side where it belongs', () => {
    const at = scaleOf(6.6, 3.5, 5.1);
    expect(at(6.6)).toBeGreaterThan(at(5.1));
    expect(at(5.1)).toBeGreaterThan(at(3.5));
  });

  it('is not drawn when nobody knows what is normal', () => {
    const { container } = render(
      <RangeScale value={5} low={null} high={null} tone="pale" lowText={null} highText={null} />,
    );
    expect(container).toBeEmptyDOMElement();
  });
});
