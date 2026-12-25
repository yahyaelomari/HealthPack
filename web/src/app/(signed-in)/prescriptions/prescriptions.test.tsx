// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import Prescriptions from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const drug = (display: string, over: object) => ({
  id: display,
  patientId: 'x1',
  practitionerId: 'p1',
  display,
  dosage: '1 tablet each morning',
  daysSupply: 30,
  refillsLeft: 2,
  timesDispensed: 0,
  status: 'ACTIVE',
  issuedAt: '2026-12-01T09:00:00Z',
  cancelReason: null,
  ...over,
});

async function show(...drugs: object[]) {
  gateway = await gatewayWith({
    'GET /api/v1/identity/me': me(),
    'GET /api/v1/practitioners/p1': { body: { id: 'p1', fullName: 'Dr. Jamie Doe' } },
    'GET /api/v1/prescriptions': pageOf(drugs),
  });
  await renderPage(Prescriptions({ params: Promise.resolve({}), searchParams: Promise.resolve({}) }));
  return screen.queryAllByRole('listitem').map((one) => within(one));
}
afterEach(() => gateway.server.close());

it('counts the first time at the pharmacy, which isn’t a refill', async () => {
  const [fresh, used] = await show(drug('Amlodipine', {}), drug('Lisinopril', { timesDispensed: 1 }));

  expect(fresh?.getByText('Ready to pick up at the pharmacy')).toBeInTheDocument();
  expect(fresh?.getByRole('img', { name: 'Can be picked up 3 more times' })).toBeInTheDocument();
  expect(used?.getByText('2 refills left')).toBeInTheDocument();
  expect(used?.getByRole('img', { name: 'Can be picked up 2 more times' })).toBeInTheDocument();
});

it('says why one was cancelled, and shows nothing left to pick up', async () => {
  const [off] = await show(drug('Ibuprofen', { status: 'CANCELLED', cancelReason: 'Hard on the kidneys' }));

  expect(off?.getByText('Cancelled')).toBeInTheDocument();
  expect(off?.getByText('Reason: Hard on the kidneys')).toBeInTheDocument();
  expect(off?.queryByRole('img')).not.toBeInTheDocument();
});

it('explains an empty list, and still says whom to ask', async () => {
  await show();

  expect(screen.getByText(/When a practitioner prescribes something/)).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Write to your practitioner' })).toHaveAttribute('href', '/chat/new');
});
