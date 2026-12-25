import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf, patientsNamed } from '../../test/gateway';
import { countWaiting, courseOf, labOrdersOf, labReport, testsWaiting } from './lab';
import { english } from '../../test/words';
import { flagInWords, isCritical, isOutside, lookOfFlag, normalRange } from './lab-words';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway?.server.close());

describe('lab results', () => {
  it('are asked for one page at a time, and one value with its code', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/lab-orders': pageOf([{ id: 'o1' }], 2, 5),
      'GET /api/v1/lab-results': pageOf([{ id: 'v2' }, { id: 'v1' }]),
    });

    expect(await labOrdersOf('x1', 2)).toEqual({ ok: true, data: { orders: [{ id: 'o1' }], page: 2, totalPages: 5 } });
    expect(await courseOf('x1', '2823-3')).toEqual({ ok: true, data: [{ id: 'v2' }, { id: 'v1' }] });
    expect(gateway.asked()).toEqual([
      'GET /api/v1/lab-orders?patientId=x1&page=2&size=20',
      'GET /api/v1/lab-results?patientId=x1&code=2823-3&size=100',
    ]);
  });

  it('of one order come with the order, or not at all', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/lab-orders/o1': { body: { id: 'o1' } },
      'GET /api/v1/lab-orders/o1/results': { body: [{ id: 'v1' }] },
      'GET /api/v1/lab-orders/o2': { body: { id: 'o2' } },
    });

    expect(await labReport('o1')).toEqual({ ok: true, data: { order: { id: 'o1' }, values: [{ id: 'v1' }] } });
    expect(await labReport('o2')).toMatchObject({ ok: false, problem: { status: 404 } });
    expect(await labReport('someone-elses')).toMatchObject({ ok: false, problem: { status: 404 } });
  });

  it('that cannot be reached are a problem to show', async () => {
    gateway = await gatewayWith({});
    expect(await labOrdersOf('x1', 0)).toMatchObject({ ok: false });
    expect(await courseOf('x1', 'a')).toMatchObject({ ok: false });
    expect(await testsWaiting(0)).toMatchObject({ ok: false });
    expect(await countWaiting()).toMatchObject({ ok: false });
  });
});

describe('tests that wait for the laboratory', () => {
  const waiting = (id: string, patientId: string, priority: string) => ({
    id,
    patientId,
    code: '24321-2',
    display: 'Panel',
    priority,
    orderedAt: '2026-12-22T10:00:00Z',
  });

  it('come in the order of the service, with the names of the patients', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/lab-orders/waiting': pageOf([waiting('o2', 'x2', 'STAT'), waiting('o1', 'x1', 'ROUTINE'), waiting('o3', 'x1', 'ROUTINE')], 1, 4),
      'POST /graphql': patientsNamed({ x1: 'Pat Jones' }),
    });

    const answer = await testsWaiting(1);

    expect(answer).toMatchObject({ ok: true, data: { page: 1, totalPages: 4 } });
    expect(answer.ok && answer.data.tests.map(({ id, patientName }) => [id, patientName])).toEqual([
      ['o2', null],
      ['o1', 'Pat Jones'],
      ['o3', 'Pat Jones'],
    ]);
    expect(gateway.asked()).toEqual(['GET /api/v1/lab-orders/waiting?page=1&size=20', 'POST /graphql']);
  });

  it('are counted without reading them all', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/lab-orders/waiting': { body: { content: [{}], page: { size: 1, number: 0, totalElements: 41, totalPages: 41 } } },
    });

    expect(await countWaiting()).toEqual({ ok: true, data: 41 });
    expect(gateway.asked()).toEqual(['GET /api/v1/lab-orders/waiting?size=1']);
  });
});

describe('the words for a value', () => {
  it('never call it normal when nobody can say', () => {
    expect(flagInWords(null, english)).toBe('No normal range given');
    expect(flagInWords('CRITICAL_HIGH', english)).toBe('Far above normal');
    expect([isCritical('CRITICAL_LOW'), isCritical('HIGH'), isCritical(null)]).toEqual([true, false, false]);
    expect([isOutside('LOW'), isOutside('NORMAL'), isOutside(null)]).toEqual([true, false, false]);
    expect((['CRITICAL_LOW', 'LOW', 'NORMAL', null] as const).map((flag) => lookOfFlag(flag).tone)).toEqual([
      'red',
      'saffron',
      'emerald',
      'pale',
    ]);
  });

  it.each([
    [3.5, 5.1, '3.5 to 5.1'],
    [null, 5.2, 'up to 5.2'],
    [60, null, 'from 60'],
    [0, null, 'from 0'],
    [null, null, null],
  ])('tell the range from %s to %s as "%s"', (referenceLow, referenceHigh, words) => {
    expect(normalRange({ referenceLow, referenceHigh }, english, String)).toBe(words);
  });
});
