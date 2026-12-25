// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { Language } from '@/words/languages';
import { gatewayWith, pageOf } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import { PatientHome } from '../patient-home';

const reader = vi.hoisted(() => ({ language: 'en' as Language }));
vi.mock('@/lib/language', () => ({ language: async () => reader.language }));
let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const booked = (id: string, slotStart: string, status = 'CONFIRMED') => ({
  id,
  patientId: 'x1',
  practitionerId: 'p1',
  slotStart,
  slotEnd: slotStart.replace('09:00', '09:30'),
  status,
  reason: 'Check-up',
  cancelReason: null,
});
const daysAgo = (days: number) => new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString();
const value = (labOrderId: string, flag: string, measuredAt = daysAgo(1)) => ({ labOrderId, flag, measuredAt });
const drug = (supplyUntil: string | null) => ({ supplyUntil });
const PATIENT = { firstName: 'Pat', prescriptions: [], labValues: [value('o1', 'HIGH')] };

async function show(patient: object | null, appointments: object[] = []) {
  gateway = await gatewayWith({
    'GET /api/v1/appointments': pageOf(appointments),
    'GET /api/v1/practitioners/p1': { body: { id: 'p1', fullName: 'Dr. Jamie Doe' } },
    'POST /graphql': patient ? { body: { data: { patient } } } : { status: 503 },
  });
  await renderPage(<PatientHome patientId="x1" />);
}
const tile = (name: RegExp) => screen.getByRole('link', { name });

beforeEach(() => {
  reader.language = 'en';
});
afterEach(() => gateway.server.close());

it('begins with the next appointment, not with the last one that was booked', async () => {
  await show(PATIENT, [
    booked('later', '2099-03-02T09:00:00Z'),
    booked('next', '2099-01-05T09:00:00Z'),
    booked('off', '2099-01-04T09:00:00Z', 'CANCELLED'),
    booked('over', '2020-01-05T09:00:00Z'),
  ]);

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Hello Pat');
  expect(screen.getByRole('link', { name: 'Look at it' })).toHaveAttribute('href', '/appointments/next');
  expect(screen.getByRole('link', { name: 'Move' })).toHaveAttribute('href', '/appointments/next/move');
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});

it('leads to every part of the record', async () => {
  await show({ ...PATIENT, prescriptions: [drug(null), drug('2099-01-01')] });

  expect(screen.getByRole('heading', { name: 'You have no appointment coming up' })).toBeInTheDocument();
  expect(tile(/^Prescriptions/)).toHaveTextContent('1 to pick up');
  const all = within(screen.getByRole('navigation')).getAllByRole('link');
  expect(all.map((one) => one.getAttribute('href'))).toEqual([
    '/book',
    '/results',
    '/prescriptions',
    '/documents',
    '/chat',
    '/invoices',
    '/messages',
  ]);
  expect(screen.getByRole('button', { name: /AI assistant/ })).toBeInTheDocument();
});

it('says first that a value is dangerous, and leads to its report', async () => {
  await show({ ...PATIENT, labValues: [value('o1', 'HIGH'), value('o2', 'CRITICAL_HIGH')] });

  const alert = screen.getByRole('alert');
  expect(alert).toHaveTextContent(/A lab value of \d+ \w+ \d{4} needs attention quickly/);
  expect(within(alert).getByRole('link')).toHaveAttribute('href', '/results/o2');
});

it('doesn’t call for attention because of a value that is weeks old', async () => {
  await show({ ...PATIENT, labValues: [value('o2', 'CRITICAL_HIGH', daysAgo(15))] });

  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});

it('still shows the appointment and the ways on when the record can’t be read', async () => {
  await show(null, [booked('next', '2099-01-05T09:00:00Z')]);

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Hello');
  expect(screen.getByRole('link', { name: 'Look at it' })).toBeInTheDocument();
  expect(tile(/^Prescriptions/)).toHaveTextContent('Your drugs and their refills');
});

it.each([
  [2, 'دواءان للاستلام'],
  [3, '3 أدوية للاستلام'],
  [11, '11 دواءً للاستلام'],
])('counts %i drugs in Arabic, and greets by name', async (count, words) => {
  reader.language = 'ar';
  await show({ ...PATIENT, prescriptions: Array.from({ length: count }, () => drug(null)) });

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('مرحباً Pat');
  expect(tile(/الوصفات/)).toHaveTextContent(words);
});
