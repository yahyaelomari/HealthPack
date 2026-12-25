// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf, patientsNamed } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import CheckInvoice from './[id]/page';
import Billing from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
beforeEach(() => vi.useFakeTimers({ now: new Date('2026-12-24T10:00:00Z'), toFake: ['Date'] }));
afterEach(async () => {
  vi.useRealTimers();
  await gateway.server.close();
});

const euros = (cents: number) => ({ cents, currency: 'EUR' });
const DRAFT = {
  id: 'i1',
  number: null,
  encounterId: 'e1',
  patientId: 'x1',
  status: 'DRAFT',
  total: euros(10700),
  amountDue: euros(10700),
  issuedOn: null,
  dueOn: null,
  createdAt: '2026-11-15T10:00:00Z',
};
const LATE = { ...DRAFT, id: 'i2', number: '2026-000003', status: 'ISSUED', issuedOn: '2026-11-10', dueOn: '2026-12-10' };
const STUCK = {
  id: 'p1',
  invoiceId: 'i2',
  status: 'FAILED',
  amount: euros(4500),
  startedAt: '2026-12-01T10:00:00Z',
  paidAt: null,
  sessionId: 'cs_1',
};
const counted = (total: number, content: object[]) => ({
  body: { content, page: { size: 1, number: 0, totalElements: total, totalPages: total } },
});

const open = (query: Record<string, string> = {}) => renderPage(Billing({ params: Promise.resolve({}), searchParams: Promise.resolve(query) }));

describe('billing', () => {
  const answers = (payments: object[] = []) => ({
    'GET /api/v1/invoices': (_: string, query: URLSearchParams) => {
      const content = query.get('status') === 'DRAFT' ? [DRAFT] : query.get('status') === 'ISSUED' ? [LATE] : [];
      return query.get('size') === '1' ? counted(query.get('status') === 'DRAFT' ? 1 : 3, content) : pageOf(content);
    },
    'GET /api/v1/payments': pageOf(payments),
    'POST /graphql': patientsNamed({ x1: 'Elena Petrova' }),
  });

  it('begins with the drafts, which somebody has to check', async () => {
    gateway = await gatewayWith(answers());
    await open();

    expect(screen.getByRole('link', { name: 'To check' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByText('1 draft')).toBeInTheDocument();
    expect(screen.getByText('3 invoices')).toBeInTheDocument();
    const [row] = screen.getAllByRole('listitem');
    expect(row).toHaveTextContent(/Elena Petrova/);
    expect(row).toHaveTextContent(/Draft of Sunday,? 15 November. The patient can’t see it yet/);
    expect(screen.getByRole('link', { name: 'Check it: draft for Elena Petrova, €107.00' })).toHaveAttribute('href', '/billing/i1');
    expect(screen.queryByText('Payments that need you')).not.toBeInTheDocument();
  });

  it('says which invoice is late, and shows payments that nobody knows the end of first', async () => {
    gateway = await gatewayWith(answers([STUCK]));
    await open({ status: 'ISSUED' });

    expect(screen.getByText('2026-000003. Was due on 10 Dec 2026')).toBeInTheDocument();
    const stuck = screen.getByRole('region', { name: 'Payments that need you' });
    expect(stuck).toHaveTextContent('Please look them up in Stripe');
    expect(within(stuck).getByRole('link', { name: 'A payment of €45.00' })).toHaveAttribute('href', '/billing/i2');
  });

  it('says so when there is nothing in a state, or no answer', async () => {
    gateway = await gatewayWith(answers());
    const { unmount } = await open({ status: 'VOID' });
    expect(screen.getByText('No invoice was made void.')).toBeInTheDocument();
    unmount();
    await gateway.server.close();

    gateway = await gatewayWith({
      'GET /api/v1/invoices': { status: 503 },
      'GET /api/v1/payments': { status: 503 },
    });
    await open();
    expect(screen.getByRole('alert')).toHaveTextContent('does not answer right now');
  });
});

describe('one invoice', () => {
  const check = () => renderPage(CheckInvoice({ params: Promise.resolve({ id: 'i1' }), searchParams: Promise.resolve({}) }));
  const line = { id: 'l1', code: 'ECG', description: 'Recording of the heartbeat', quantity: 1, unitPrice: euros(4200), total: euros(4200) };
  const full = { ...DRAFT, lines: [line], covered: euros(0), voidReason: null };

  it('is checked line by line before the patient gets it', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/invoices/i1': { body: full },
      'GET /api/v1/invoices/prices': pageOf([]),
      'POST /graphql': patientsNamed({ x1: 'Elena Petrova' }),
    });
    await check();

    expect(screen.getByRole('heading', { level: 1, name: 'Draft of an invoice' })).toBeInTheDocument();
    expect(screen.getByText(/^For/)).toHaveTextContent(/For Elena Petrova. Made on Sunday,? 15 November. Draft, the patient/);
    expect(screen.getByRole('button', { name: 'Issue the invoice' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove: Recording of the heartbeat' })).toBeInTheDocument();
    expect(screen.queryByText('Ask an insurer to pay')).not.toBeInTheDocument();
  });

  it('can’t be issued while it is empty, and a name that is missing is said', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/invoices/i1': { body: { ...full, lines: [] } },
      'GET /api/v1/invoices/prices': pageOf([]),
    });
    await check();

    expect(screen.getByText('Nothing is on it yet.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Issue the invoice' })).not.toBeInTheDocument();
    expect(screen.getByText(/^For/)).toHaveTextContent('For a patient whose name can’t be shown right now.');
  });

  it('that is issued can go to an insurer or be made void, and nothing on it changes', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/invoices/i1': { body: { ...full, ...LATE, id: 'i1' } },
      'GET /api/v1/invoices/i1/payments': pageOf([STUCK]),
      'GET /api/v1/invoices/i1/claims': pageOf([]),
      'POST /graphql': patientsNamed({ x1: 'Elena Petrova' }),
    });
    await check();

    expect(screen.getByRole('heading', { level: 1, name: 'Invoice 2026-000003' })).toBeInTheDocument();
    expect(screen.getByText('Ask an insurer to pay')).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Make it void' })).toHaveTextContent('The patient sees the reason.');
    expect(screen.getByRole('region', { name: 'Payments' })).toHaveTextContent('cs_1');
    expect(screen.queryByRole('button', { name: /^Remove/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
  });
});
