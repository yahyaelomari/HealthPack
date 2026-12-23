import { expect, it } from 'vitest';
import { pageNumber } from './pages';

it.each([
  ['1', 0],
  ['3', 2],
  ['0', 0],
  ['-1', 0],
  ['x', 0],
  ['99999999999', 0],
  [undefined, 0],
  [['2'], 0],
])('page %j is number %d for the services', (text, number) => {
  expect(pageNumber(text)).toBe(number);
});
