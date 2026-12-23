import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf } from '../../test/gateway';
import { courseOf, labOrdersOf, labReport } from './lab';
import { flagInWords, isCritical, normalRange, statusInWords } from './lab-words';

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
  });
});

describe('the words for a value', () => {
  it('never call it normal when nobody can say', () => {
    expect(flagInWords(null)).toBe('No normal range given');
    expect(flagInWords('CRITICAL_HIGH')).toBe('Far above normal');
    expect([isCritical('CRITICAL_LOW'), isCritical('HIGH'), isCritical(null)]).toEqual([true, false, false]);
    expect(statusInWords('ORDERED')).toBe('Waiting for the laboratory');
  });

  it.each([
    [3.5, 5.1, '3.5 to 5.1'],
    [null, 5.2, 'up to 5.2'],
    [60, null, 'from 60'],
    [0, null, 'from 0'],
    [null, null, null],
  ])('tell the range from %s to %s as "%s"', (referenceLow, referenceHigh, words) => {
    expect(normalRange({ referenceLow, referenceHigh })).toBe(words);
  });
});
