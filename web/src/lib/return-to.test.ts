import { expect, it } from 'vitest';
import { returnPath } from './return-to';

it.each(['/appointments', '/book?practitioner=1&from=2026-12-24', '/'])('goes back to %s', (path) => {
  expect(returnPath(path)).toBe(path);
});

it.each([
  null,
  '',
  'https://evil.example',
  '//evil.example',
  '/\\evil.example',
  '/\t/evil.example',
  '/.//evil.example',
  'javascript:alert(1)',
  '/login',
  '/login/callback?code=1',
  '/logout',
])('never leaves the app or repeats the login: %j', (path) => {
  expect(returnPath(path)).toBe('/');
});
