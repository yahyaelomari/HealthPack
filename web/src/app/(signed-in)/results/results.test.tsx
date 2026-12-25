// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf, patientsNamed } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import LabReport from './[id]/page';
import LabResults from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const order = (id: string, status: string) => ({
  id,
  patientId: 'x1',
  practitionerId: 'p1',
  display: 'Basic metabolic panel',
  priority: 'ROUTINE',
  status,
  orderedAt: '2026-12-01T09:00:00Z',
});
const value = (code: string, display: string, measured: number, flag: string) => ({
  id: code,
  code,
  display,
  value: measured,
  unit: 'mmol/L',
  referenceLow: 3.5,
  referenceHigh: 5.1,
  flag,
  measuredAt: '2026-12-01T10:00:00Z',
});
const POTASSIUM = value('2823-3', 'Potassium', 6.6, 'CRITICAL_HIGH');
const SODIUM = value('2951-2', 'Sodium', 4.2, 'NORMAL');

async function open(routes: Parameters<typeof gatewayWith>[0]) {
  gateway = await gatewayWith({ 'GET /api/v1/identity/me': me(), ...routes });
}
const report = (values: object[]) => ({
  'GET /api/v1/lab-orders/o1': { body: order('o1', 'RESULTED') },
  'GET /api/v1/lab-orders/o1/results': { body: values },
});
const showReport = () => renderPage(LabReport({ params: Promise.resolve({ id: 'o1' }), searchParams: Promise.resolve({}) }));
afterEach(() => gateway.server.close());

it('the list leads to the values of a test only when they are there', async () => {
  await open({ 'GET /api/v1/lab-orders': pageOf([order('o2', 'ORDERED'), order('o1', 'RESULTED')]) });
  await renderPage(LabResults({ params: Promise.resolve({}), searchParams: Promise.resolve({}) }));

  const [waiting, done] = screen.getAllByRole('listitem');
  expect(waiting).toHaveTextContent('Waiting for the laboratory');
  expect(within(waiting as HTMLElement).queryByRole('link')).not.toBeInTheDocument();
  expect(within(done as HTMLElement).getByRole('link', { name: /^See the values of Basic metabolic panel/ })).toHaveAttribute(
    'href',
    '/results/o1',
  );
});

describe('a report', () => {
  it('says above the values that one of them is dangerous, and what to do', async () => {
    await open(report([POTASSIUM, SODIUM]));
    await showReport();

    expect(screen.getByRole('heading', { name: 'A value here needs attention quickly' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Write to your practitioner' })).toBeInTheDocument();
    const [potassium] = within(screen.getByRole('list', { name: 'Values' })).getAllByRole('listitem');
    expect(potassium).toHaveTextContent('Far above normal');
    expect(within(potassium as HTMLElement).getByRole('link')).toHaveAttribute('href', '/results/values/2823-3');
  });

  it('warns of nothing when every value is normal', async () => {
    await open(report([SODIUM]));
    await showReport();

    expect(screen.queryByRole('heading', { name: 'A value here needs attention quickly' })).not.toBeInTheDocument();
    expect(screen.getByText(/isn’t always a problem/)).toBeInTheDocument();
  });

  it('tells a practitioner whose it is, and not what a patient should do', async () => {
    await open({
      ...report([POTASSIUM]),
      'GET /api/v1/identity/me': me({ roles: ['PRACTITIONER'], patientId: null, practitionerId: 'p1' }),
      'POST /graphql': patientsNamed({ x1: 'Pat Jones' }),
    });
    await showReport();

    expect(screen.getByText('Pat Jones').parentElement).toHaveTextContent('For Pat Jones');
    expect(screen.queryByRole('button', { name: 'Write to your practitioner' })).not.toBeInTheDocument();
    expect(screen.queryByText(/isn’t always a problem/)).not.toBeInTheDocument();
  });
});
