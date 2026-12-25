import { expect, it } from 'vitest';
import { detailIn } from './answer';

it("finds the service's own words in what it answered", () => {
  expect(detailIn({ status: 409, detail: 'That slot was just taken' })).toBe('That slot was just taken');
});

it.each([undefined, null, '', 'text', {}, { detail: '' }, { detail: 5 }])('finds none in %j', (body) => {
  expect(detailIn(body)).toBeNull();
});
