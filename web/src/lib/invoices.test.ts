import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf, patientsNamed } from '../../test/gateway';
import { invoicesIn, invoicesOf, isLate, prices, stateInWords } from './invoices';
import { english } from '../../test/words';
import { moneyIn } from './money';
import { clinicTimes } from './times';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway?.server.close());

describe('invoices', () => {
  it('of a patient are asked for with their ID', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/invoices': pageOf([{ id: 'i1' }], 2, 5) });

    expect(await invoicesOf('x1', 2)).toEqual({
      ok: true,
      data: { invoices: [{ id: 'i1' }], page: 2, totalPages: 5 },
    });
    expect(gateway.asked()).toEqual(['GET /api/v1/invoices?patientId=x1&page=2&size=20']);
  });

  it('in one state come with the names of the patients, looked up in one call', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/invoices': pageOf([
        { id: 'i1', patientId: 'x1' },
        { id: 'i2', patientId: 'x1' },
        { id: 'i3', patientId: 'gone' },
      ]),
      'POST /graphql': patientsNamed({ x1: 'Pat Jones' }),
    });

    const answer = await invoicesIn('DRAFT', 0);

    expect(answer.ok && answer.data.invoices.map((one) => one.patientName)).toEqual(['Pat Jones', 'Pat Jones', null]);
    expect(gateway.asked()).toEqual(['GET /api/v1/invoices?status=DRAFT&page=0&size=20', 'POST /graphql']);
  });

  it('that cannot be reached are a problem to show', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/invoices': { status: 403 } });
    expect(await invoicesIn('DRAFT', 0)).toMatchObject({ ok: false, problem: { status: 403 } });
    expect(await prices()).toMatchObject({ ok: false, problem: { status: 404 } });
  });

  it.each([
    { status: 'DRAFT', dueOn: null, words: 'Draft, the patient can’t see it yet', late: false },
    { status: 'ISSUED', dueOn: '2026-12-24', words: 'To pay by 24 Dec 2026', late: false },
    { status: 'ISSUED', dueOn: '2026-12-23', words: 'To pay by 23 Dec 2026', late: false },
    { status: 'ISSUED', dueOn: '2026-12-22', words: 'Was due on 22 Dec 2026', late: true },
    { status: 'ISSUED', dueOn: null, words: 'To pay', late: false },
    { status: 'PAID', dueOn: '2026-12-22', words: 'Paid', late: false },
    { status: 'VOID', dueOn: '2026-12-22', words: 'Void, nothing to pay', late: false },
  ] as const)('say "$words"', ({ words, late, ...state }) => {
    expect(stateInWords(state, '2026-12-23', english, clinicTimes('Europe/Paris', 'en-GB'))).toBe(words);
    expect(isLate(state, '2026-12-23')).toBe(late);
  });

  it('show amounts with their currency', () => {
    const invoiced = { cents: 125_000, currency: 'EUR' };
    expect(moneyIn('en-GB')(invoiced)).toBe('€1,250.00');
    expect(moneyIn('en-GB')({ cents: 5, currency: 'EUR' })).toBe('€0.05');
    expect(moneyIn('fr-FR')(invoiced)).toBe('1\u202f250,00\u00a0€');
  });
});
