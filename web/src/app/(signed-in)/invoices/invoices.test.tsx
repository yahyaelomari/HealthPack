// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf } from '../../../../test/gateway';
import { renderPage, screen } from '../../../../test/react';
import Invoices from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const euros = (cents: number) => ({ cents, currency: 'EUR' });
const bill = (number: string, status: string, over: object = {}) => ({
  id: number,
  patientId: 'x1',
  number,
  status,
  total: euros(8500),
  amountDue: euros(2500),
  issuedOn: '2026-12-01',
  dueOn: '2099-01-19',
  ...over,
});

async function show(...bills: object[]) {
  gateway = await gatewayWith({ 'GET /api/v1/identity/me': me(), 'GET /api/v1/invoices': pageOf(bills) });
  await renderPage(Invoices({ params: Promise.resolve({}), searchParams: Promise.resolve({}) }));
  return screen.queryAllByRole('listitem').map((one) => one.textContent);
}
afterEach(() => gateway.server.close());

it('shows what is left to pay, and for the others what they came to', async () => {
  const [due, late, paid, off] = await show(
    bill('4', 'ISSUED'),
    bill('3', 'ISSUED', { dueOn: '2020-03-12' }),
    bill('2', 'PAID', { amountDue: euros(0) }),
    bill('1', 'VOID'),
  );

  expect(due).toMatch(/To pay by 19 Jan 2099.*€25\.00/);
  expect(late).toMatch(/Was due on 12 Mar 2020/);
  expect(paid).toMatch(/Paid.*€85\.00/);
  expect(off).toMatch(/Void, nothing to pay.*€85\.00/);
  expect(screen.getByText('€85.00', { selector: 's' })).toBeInTheDocument();
  expect(screen.getAllByRole('link').map((one) => one.getAttribute('aria-label'))).toEqual([
    'Look at invoice 4 and pay it',
    'Look at invoice 3 and pay it',
    'Look at invoice 2',
    'Look at invoice 1',
  ]);
});

it('explains an empty list', async () => {
  await show();

  expect(screen.getByText(/There is nothing to pay/)).toBeInTheDocument();
});
