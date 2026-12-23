import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { CookieJar } from '../../test/cookies';
import { json, serve, type TestServer } from '../../test/server';
import { answerTo, scheduling } from './gateway';
import { writeSession } from './session';

const jar = vi.hoisted(() => ({ current: undefined as unknown }));
vi.mock('next/headers', () => ({ cookies: async () => jar.current }));

let gateway: TestServer;

beforeEach(async () => {
  const cookies = new CookieJar();
  jar.current = cookies;
  gateway = await serve(({ url }, response) => {
    if (url.includes('/slots/release')) {
      response.writeHead(204).end();
    } else if (url.includes('/appointments/taken')) {
      json(response, 409, { status: 409, detail: 'That slot was just taken' }, { 'X-Correlation-Id': 'abc-1' });
    } else if (url.includes('/appointments/unknown-login')) {
      response.writeHead(401).end();
    } else {
      json(response, 200, { timeZone: 'Europe/Paris', slots: [] });
    }
  });
  vi.stubEnv('GATEWAY_URL', `${gateway.url}/`);
  await writeSession(cookies, { accessToken: 'token-1', refreshToken: 'r', idToken: 'i', expiresAt: 1 });
});

afterEach(() => gateway.close());

const appointment = (id: string) =>
  answerTo(scheduling().GET('/api/v1/appointments/{id}', { params: { path: { id } } }));

it('asks as the person who is logged in, with values that cannot change the address', async () => {
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners/{practitionerId}/slots', {
      params: { path: { practitionerId: '../../patients?x=' }, query: { from: '2026-12-24', days: 7 } },
    }),
  );

  expect(answer).toEqual({ ok: true, data: { timeZone: 'Europe/Paris', slots: [] } });
  expect(gateway.received[0]).toMatchObject({
    url: '/api/v1/practitioners/..%2F..%2Fpatients%3Fx%3D/slots?from=2026-12-24&days=7',
    headers: { authorization: 'Bearer token-1' },
  });
});

it("passes the service's refusal on", async () => {
  expect(await appointment('taken')).toEqual({
    ok: false,
    problem: { status: 409, detail: 'That slot was just taken', correlationId: 'abc-1' },
  });
});

it('understands an answer without a body, good or bad', async () => {
  const body = { practitionerId: 'p', slotStart: 's', slotEnd: 'e' };
  expect(await answerTo(scheduling().POST('/api/v1/slots/release', { body }))).toMatchObject({ ok: true });
  expect(JSON.parse(gateway.received[0]?.body ?? '')).toEqual(body);
  expect(await appointment('unknown-login')).toMatchObject({ ok: false, problem: { status: 401 } });
});

it('sends no made-up token without a login', async () => {
  jar.current = new CookieJar();

  await appointment('x');

  expect(gateway.received[0]?.headers.authorization).toBeUndefined();
});

it('says so when the gateway is away', async () => {
  vi.stubEnv('GATEWAY_URL', 'http://127.0.0.1:1');

  expect(await appointment('x')).toMatchObject({ ok: false, problem: { status: 503 } });
});
