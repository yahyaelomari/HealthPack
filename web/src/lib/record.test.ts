import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../test/gateway';
import { recordOf } from './record';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway.server.close());

const PATIENT = { id: 'x1', mrn: 'P-1', firstName: 'Pat', lastName: 'Jones', upcomingAppointments: [], prescriptions: [] };

it('asks once, and says for each missing part why it is missing', async () => {
  gateway = await gatewayWith({
    'POST /graphql': {
      body: {
        data: { patient: { ...PATIENT, labValues: null, timeline: null } },
        errors: [
          { message: 'Lab values are not available', path: ['patient', 'labValues'], extensions: { classification: 'UNAVAILABLE' } },
        ],
      },
    },
  });

  const answer = await recordOf('x1');

  expect(answer).toMatchObject({
    ok: true,
    data: {
      firstName: 'Pat',
      prescriptions: { ok: true, data: [] },
      labValues: { ok: false, problem: { status: 503, detail: 'Lab values are not available' } },
      timeline: { ok: false, problem: { status: 500 } },
    },
  });
  expect(gateway.asked()).toEqual(['POST /graphql']);
  expect(JSON.parse(gateway.server.received[0]?.body ?? '')).toMatchObject({ variables: { id: 'x1' } });
});

it.each([
  [{ data: { patient: null }, errors: [{ message: 'No such patient', path: ['patient'], extensions: { classification: 'NOT_FOUND' } }] }, 404],
  [{ data: { patient: null } }, 500],
  [{ data: null, errors: [{ message: 'Too deep' }] }, 500],
])('has no record for %o', async (body, status) => {
  gateway = await gatewayWith({ 'POST /graphql': { body } });

  expect(await recordOf('x9')).toMatchObject({ ok: false, problem: { status } });
});
