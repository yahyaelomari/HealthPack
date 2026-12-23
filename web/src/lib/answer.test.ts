import { expect, it } from 'vitest';
import { problemOf } from './answer';

const response = (status: number) => new Response(null, { status, headers: { 'X-Correlation-Id': 'abc-1' } });

it("shows the service's own words, and the number that finds the request", () => {
  expect(problemOf(response(409), { status: 409, detail: 'That slot was just taken' })).toEqual({
    status: 409,
    detail: 'That slot was just taken',
    correlationId: 'abc-1',
  });
});

it.each([undefined, '', 'text', {}, { detail: '' }, { detail: 5 }])('has words of its own for %j', (body) => {
  expect(problemOf(response(401), body).detail).toContain('log in again');
  expect(problemOf(response(500), body).detail).toContain('went wrong on our side');
});
