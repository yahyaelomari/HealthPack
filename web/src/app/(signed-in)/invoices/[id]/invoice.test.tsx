// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, render, renderPage, screen } from '../../../../../test/react';
import { gatewayWith } from '../../../../../test/gateway';
import OneInvoice from './page';
import { Confirming } from './paying';

let gateway: Awaited<ReturnType<typeof gatewayWith>> | undefined;
const { redirect, refresh, router } = vi.hoisted(() => {
  const again = vi.fn();
  return { redirect: vi.fn(), refresh: again, router: { refresh: again } };
});
vi.mock('next/headers', () => ({ cookies: async () => gateway?.cookies }));
vi.mock('next/navigation', () => ({ redirect, useRouter: () => router }));

const euros = (cents: number) => ({ cents, currency: 'EUR' });
const STRIPE = 'https://checkout.stripe.com/c/pay/cs_test_1';
const invoice = {
  id: 'i1',
  number: '2026-000004',
  status: 'ISSUED',
  lines: [],
  total: euros(8500),
  covered: euros(0),
  amountDue: euros(8500),
  issuedOn: '2026-12-20',
  dueOn: '2099-01-19',
  voidReason: null,
};
const listOf = (content: object[]) => ({ body: { content, page: { number: 0, totalPages: 1 } } });
const payment = (status: string) => ({
  id: 'p1',
  status,
  amount: euros(8500),
  sessionId: 'cs_test_1',
  startedAt: '2026-12-23T10:00:00Z',
  paidAt: status === 'PAID' ? '2026-12-23T10:01:00Z' : null,
});

interface Shown {
  changed?: object;
  payments?: object[];
  claims?: object[];
  query?: Record<string, string>;
}

async function show({ changed = {}, payments = [], claims = [], query = {} }: Shown = {}) {
  gateway = await gatewayWith({
    'GET /api/v1/invoices/i1': { body: { ...invoice, ...changed } },
    'GET /api/v1/invoices/i1/payments': listOf(payments),
    'GET /api/v1/invoices/i1/claims': listOf(claims),
    'POST /api/v1/invoices/i1/payments': { body: { paymentId: 'p1', url: STRIPE } },
  });
  await renderPage(OneInvoice({ params: Promise.resolve({ id: 'i1' }), searchParams: Promise.resolve(query) }));
}

/** The names in it have an element of their own. */
const sentence = (words: RegExp) =>
  screen.getByText((_, element) => element?.tagName === 'P' && words.test(element.textContent));

beforeEach(() => {
  redirect.mockReset();
  refresh.mockReset();
});
afterEach(async () => {
  vi.useRealTimers();
  await gateway?.server.close();
  gateway = undefined;
});

describe('an invoice of the patient', () => {
  it('can be paid on the page of Stripe', async () => {
    await show();

    await userEvent.click(screen.getByRole('button', { name: 'Pay €85.00' }));

    await vi.waitFor(() => expect(redirect).toHaveBeenCalledWith(STRIPE));
  });

  it('asks only for what the insurer leaves', async () => {
    await show({ changed: { covered: euros(6000), amountDue: euros(2500) } });

    expect(screen.getByRole('button', { name: 'Pay €25.00' })).toBeInTheDocument();
  });

  it('waits for the answer of the insurer', async () => {
    await show({ claims: [{ id: 'c1', status: 'OPEN', insurer: 'Example Care' }] });

    expect(sentence(/We asked Example Care what they pay/)).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('says why an insurer does not pay, and can be paid then', async () => {
    await show({ claims: [{ id: 'c1', status: 'DENIED', insurer: 'Example Care', reason: 'Not insured' }] });

    expect(sentence(/Example Care doesn’t pay for this. They say: Not insured/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Pay €85.00' })).toBeInTheDocument();
  });

  it('goes on with a payment that was left', async () => {
    await show({ payments: [payment('WAITING')] });

    expect(screen.getByRole('button', { name: 'Go on paying €85.00' })).toBeInTheDocument();
  });

  it('offers no second payment to somebody who has just paid', async () => {
    await show({ payments: [payment('WAITING')], query: { paid: '' } });

    expect(screen.getByRole('status')).toHaveTextContent('We are waiting for Stripe to confirm');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it.each([
    ['ISSUED', 'PAID'],
    ['PAID', 'WAITING'],
  ])('looks again when the money arrives between the two answers: %s and %s', async (status, ofPayment) => {
    await show({ changed: { status }, payments: [payment(ofPayment)], query: { paid: '' } });

    expect(screen.getByRole('status')).toHaveTextContent('We are waiting for Stripe to confirm');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('still shows what the patient paid when nothing is due any more', async () => {
    await show({ changed: { status: 'PAID', covered: euros(6000), amountDue: euros(0) }, payments: [payment('PAID')] });

    expect(screen.getByRole('row', { name: 'Patient’s share €25.00' })).toBeInTheDocument();
  });

  it('has nothing left to pay once the money is here', async () => {
    await show({ changed: { status: 'PAID' }, payments: [payment('PAID')], query: { paid: '' } });

    expect(screen.getByText(/paid on Wednesday 23 December/)).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Get the receipt' })).toHaveAttribute('href', '/documents');
  });

  it('promises no receipt when the insurer paid all of it', async () => {
    await show({ changed: { status: 'PAID', covered: euros(8500), amountDue: euros(0) } });

    expect(screen.getByText('Paid')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Get the receipt' })).not.toBeInTheDocument();
  });

  it('says that nothing was paid yet, also after a try that came to nothing', async () => {
    await show({ payments: [payment('EXPIRED')] });

    expect(screen.getByText('Nothing was paid yet.')).toBeInTheDocument();
  });

  it.each([
    ['REFUNDING', /on its way back to the card/],
    ['REFUNDED', /went back to the card/],
    ['FAILED', /If the money has left your account, please don’t pay again/],
  ])('explains a payment that is %s', async (status, words) => {
    await show({ payments: [payment(status)] });

    expect(screen.getByText(words)).toBeInTheDocument();
    expect(screen.queryByText(/cs_test_1/)).not.toBeInTheDocument();
  });

  it('shows the invoice even when its payments can’t be read', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/invoices/i1': { body: invoice },
      'GET /api/v1/invoices/i1/payments': { status: 503 },
      'GET /api/v1/invoices/i1/claims': listOf([]),
    });
    await renderPage(OneInvoice({ params: Promise.resolve({ id: 'i1' }), searchParams: Promise.resolve({}) }));

    expect(screen.getByRole('heading', { name: 'Invoice 2026-000004' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});

describe('waiting for the confirmation', () => {
  it('looks again every three seconds, and stops after a minute', () => {
    vi.useFakeTimers();
    render(<Confirming />);

    act(() => vi.advanceTimersByTime(3000));
    expect(refresh).toHaveBeenCalledTimes(1);

    act(() => vi.advanceTimersByTime(10 * 60 * 1000));
    expect(refresh).toHaveBeenCalledTimes(20);
    expect(screen.getByRole('status')).toHaveTextContent('You don’t have to pay again');
  });
});
