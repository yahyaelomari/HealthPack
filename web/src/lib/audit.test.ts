import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf, patientsNamed } from '../../test/gateway';
import { entriesFor, hrefOf, lastCheck, wantedIn } from './audit';
import { english } from '../../test/words';
import { factInWords } from './audit-words';
import { clinicTimes } from './times';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
afterEach(() => gateway?.server.close());

const PAT = 'bbbbbbbb-0000-4000-8000-000000000001';
const DOE = 'aaaaaaaa-0000-4000-8000-000000000002';
const paris = clinicTimes('Europe/Paris', 'en-GB');
const entry = (over: object) => ({ position: 7, type: 'encounter.started', patientId: PAT, actor: DOE, ...over });

describe('the address bar', () => {
  it('says what to look for, and gives the same address again', () => {
    const wanted = wantedIn({ patient: PAT, login: DOE, what: 'encounter.started', from: '2026-12-01', until: '2026-12-24' });

    expect(hrefOf(wanted, 3)).toBe(
      `/audit?patient=${PAT}&login=${DOE}&what=encounter.started&from=2026-12-01&until=2026-12-24&page=3`,
    );
    expect(hrefOf({ ...wanted, login: undefined, from: undefined, until: undefined })).toBe(
      `/audit?patient=${PAT}&what=encounter.started`,
    );
  });

  it('can hold anything, and what makes no sense is left out', () => {
    const wanted = wantedIn({ patient: 'x', login: [DOE, DOE], what: 'toString', from: '2026-02-30', until: '' });

    expect(Object.values(wanted).every((one) => one === undefined)).toBe(true);
    expect(hrefOf(wanted)).toBe('/audit');
  });
});

describe('the entries', () => {
  it('are asked for from the first day until the end of the last one, by the clock of the clinic', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/audit/entries': pageOf([], 1, 2),
      'POST /graphql': patientsNamed({ [PAT]: 'Pat Jones' }),
    });

    const answer = await entriesFor(
      { patient: PAT, login: DOE, what: 'encounter.started', from: '2026-12-01', until: '2026-12-24' },
      1,
      paris,
    );

    const query = new URL(gateway.server.received[0]?.url ?? '', 'http://x').searchParams;
    expect(Object.fromEntries(query)).toEqual({
      patientId: PAT,
      actor: DOE,
      type: 'encounter.started',
      from: '2026-11-30T23:00:00.000Z',
      until: '2026-12-24T23:00:00.000Z',
      page: '1',
      size: '20',
    });
    // Whose records they are is known even when there are none
    expect(answer).toEqual({ ok: true, data: { entries: [], about: 'Pat Jones', page: 1, totalPages: 2 } });
  });

  it('have the name of each patient, looked up in one call, and none when it is about nobody', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/audit/entries': pageOf([
        entry({ position: 9 }),
        entry({ position: 8, type: 'practitioner.registered', patientId: null, actor: null }),
        entry({ position: 7 }),
      ]),
      'POST /graphql': patientsNamed({ [PAT]: 'Pat Jones' }),
    });

    const answer = await entriesFor({}, 0, paris);

    expect(answer.ok && answer.data.entries.map((one) => one.patientName)).toEqual(['Pat Jones', null, 'Pat Jones']);
    expect(answer.ok && answer.data.about).toBeNull();
    expect(gateway.asked()).toEqual(['GET /api/v1/audit/entries?page=0&size=20', 'POST /graphql']);
  });

  it('say why when the service refuses', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/audit/entries': { status: 403, body: { detail: 'Only for ADMIN' } } });

    const answer = await entriesFor({}, 0, paris);

    expect(answer).toMatchObject({ ok: false, problem: { status: 403, detail: 'Only for ADMIN' } });
  });

  it('are named in plain words, and a new kind by its own name', () => {
    expect(factInWords('encounter.started', english)).toBe('Visit started');
    expect(factInWords('robot.built', english)).toBe('robot.built');
  });
});

describe('the last check', () => {
  it('is what the service found', async () => {
    const check = { checkedAt: '2026-12-23T01:00:00Z', intact: true, entries: 12, brokenAt: null, problem: null };
    gateway = await gatewayWith({ 'GET /api/v1/audit/verification': { body: check } });

    expect(await lastCheck()).toEqual({ ok: true, data: check });
  });

  it('can be missing, which is not the same as a service that is down', async () => {
    gateway = await gatewayWith({});
    expect(await lastCheck()).toEqual({ ok: true, data: null });
    await gateway.server.close();

    gateway = await gatewayWith({ 'GET /api/v1/audit/verification': { status: 503 } });
    expect(await lastCheck()).toMatchObject({ ok: false, problem: { status: 503 } });
  });
});
