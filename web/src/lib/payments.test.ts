import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../test/gateway';
import { centsOf } from './money';
import { claimsOf, isOpen, paymentsOf, stuckPayments } from './payments';

let gateway: Awaited<ReturnType<typeof gatewayWith>> | undefined;
vi.mock('next/headers', () => ({ cookies: async () => gateway?.cookies }));

afterEach(async () => {
  await gateway?.server.close();
  gateway = undefined;
});

const listOf = (id: string) => ({ body: { content: [{ id }], page: { number: 0, totalPages: 1 } } });

it('finds the payments and claims of an invoice, and the payments that are stuck', async () => {
  gateway = await gatewayWith({
    'GET /api/v1/invoices/i1/payments': listOf('p1'),
    'GET /api/v1/invoices/i1/claims': listOf('c1'),
    'GET /api/v1/payments': listOf('p2'),
  });

  expect(await paymentsOf('i1')).toEqual({ ok: true, data: [{ id: 'p1' }] });
  expect(await claimsOf('i1')).toEqual({ ok: true, data: [{ id: 'c1' }] });
  expect(await stuckPayments()).toEqual({ ok: true, data: [{ id: 'p2' }] });
  expect(gateway.asked().at(-1)).toBe('GET /api/v1/payments?status=FAILED&size=20');
});

it('passes a refusal on', async () => {
  gateway = await gatewayWith({ 'GET /api/v1/invoices/i1/claims': { status: 404 } });

  expect(await claimsOf('i1')).toMatchObject({ ok: false, problem: { status: 404 } });
});

it('knows which payments may still bring money', () => {
  const all = ['STARTED', 'WAITING', 'PAID', 'EXPIRED', 'REFUNDING', 'REFUNDED', 'FAILED'] as const;

  expect(all.filter((status) => isOpen({ status }))).toEqual(['STARTED', 'WAITING']);
});

it.each([
  ['85', 8500],
  ['1.15', 115], // 114.99999999999999 as a number
  ['0.01', 1],
])('reads %s as %i cents', (typed, cents) => {
  expect(centsOf(typed)).toBe(cents);
});
