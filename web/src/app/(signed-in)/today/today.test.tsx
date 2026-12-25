// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { Language } from '@/words/languages';
import { gatewayWith, me, pageOf, patientsNamed } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import { takeStep } from '../visit-steps';
import Today from './page';

const reader = vi.hoisted(() => ({ language: 'en' as Language }));
vi.mock('@/lib/language', () => ({ language: async () => reader.language }));
let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('../visit-steps', () => ({ takeStep: vi.fn() }));

const DAY = 'GET /api/v1/practitioners/p1/appointments';
const booked = (id: string, patientId: string, time: string, status: string, over: object = {}) => ({
  id,
  patientId,
  practitionerId: 'p1',
  slotStart: `2026-12-24T${time}:00Z`,
  slotEnd: `2026-12-24T${time.replace(/:.*/, ':59')}:00Z`,
  status,
  reason: null,
  cancelReason: null,
  version: 0,
  ...over,
});
const MORNING = pageOf([
  booked('a1', 'x1', '09:00', 'COMPLETED'),
  booked('a2', 'x2', '10:00', 'CONFIRMED'),
  booked('a3', 'x3', '14:00', 'CONFIRMED', { reason: 'Check-up' }),
  booked('a4', 'x1', '15:00', 'CONFIRMED'),
  booked('a5', 'x2', '16:00', 'CANCELLED', { cancelReason: 'Trip was cancelled' }),
  booked('a6', 'x4', '17:00', 'REQUESTED'),
]);

const value = (code: string, display: string, flag: string) => ({
  labOrderId: 'o1',
  code,
  display,
  value: '6.90',
  unit: 'mmol/L',
  referenceLow: '3.5',
  referenceHigh: '5.1',
  flag,
  measuredAt: '2026-12-22T10:00:00Z',
});
const RECORD = {
  id: 'x3',
  mrn: 'P-3',
  firstName: 'Ingrid',
  lastName: 'Solberg',
  birthDate: '1958-08-09',
  deceasedOn: null,
  closed: false,
  upcomingAppointments: [],
  prescriptions: [],
  labValues: [
    value('1', 'Glucose', 'NORMAL'),
    value('2', 'Sodium', 'HIGH'),
    value('3', 'Potassium', 'CRITICAL_HIGH'),
    value('4', 'Calcium', 'LOW'),
  ],
  timeline: [],
};
const named = patientsNamed({ x1: 'Pat Jones', x2: 'Omar Haddad', x3: 'Ingrid Solberg' });
/** Names for the list, and the whole record of whoever is next. */
const graph = (asked: string) => (asked.includes('query Record') ? { body: { data: { patient: RECORD } } } : named(asked));

async function show(routes: Parameters<typeof gatewayWith>[0] = {}, day?: string) {
  gateway = await gatewayWith({
    'GET /api/v1/identity/me': me({ roles: ['PRACTITIONER'], patientId: null, practitionerId: 'p1' }),
    [DAY]: MORNING,
    'GET /api/v1/lab-orders/waiting': pageOf([{ id: 'o1' }, { id: 'o2' }, { id: 'o3' }]),
    'GET /api/v1/chat/rooms': pageOf([{ id: 'r1', unread: 2 }, { id: 'r2', unread: 0 }, { id: 'r3', unread: 3 }]),
    'POST /graphql': graph,
    ...routes,
  });
  await renderPage(Today({ params: Promise.resolve({}), searchParams: Promise.resolve(day ? { day } : {}) }));
}

const appointments = () => within(screen.getByRole('list', { name: 'Appointments' })).getAllByRole('listitem');
const shortcuts = () =>
  within(screen.getByRole('navigation', { name: 'What else waits' }))
    .getAllByRole('link')
    .map((link) => [link.textContent, link.getAttribute('href')]);

beforeEach(() => {
  reader.language = 'en';
  vi.stubEnv('CLINIC_TIME_ZONE', 'UTC');
  vi.mocked(takeStep).mockReset().mockResolvedValue(null);
  vi.useFakeTimers({ toFake: ['Date'], now: Date.parse('2026-12-24T12:00:00Z') });
});
afterEach(async () => {
  vi.useRealTimers();
  await gateway.server.close();
});

it('says for every appointment of the day where it stands', async () => {
  await show();

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Thursday 24 December');
  const texts = appointments().map((row) => row.textContent);
  expect(texts).toHaveLength(6);
  expect(texts[0]).toMatch(/9:00Pat JonesDone$/);
  expect(texts[1]).toMatch(/10:00Omar HaddadNot finishedVisitMark as done$/);
  expect(texts[2]).toMatch(/14:00Ingrid SolbergCheck-upNext$/);
  expect(texts[3]).toMatch(/15:00Pat JonesConfirmed$/);
  expect(texts[4]).toMatch(/16:00Omar HaddadCancelledTrip was cancelled$/);
  expect(texts[5]).toMatch(/17:00The name can’t be shown right nowConfirm$/);
});

it('puts whoever is next first, with the values that stand out, the dangerous one before the others', async () => {
  await show();

  const next = within(screen.getByRole('region', { name: 'Ingrid Solberg' }));
  expect(next.getByText(/^Next, at 14:00$/)).toBeInTheDocument();
  expect(next.getByText(/68 years old/)).toHaveTextContent('Check-up, 68 years old');
  const [first, second, ...more] = next.getAllByRole('listitem');
  expect(first).toHaveTextContent(/^Potassium6.90 mmol\/L.*Far above normal22 Dec 2026$/);
  expect(second).toHaveTextContent(/^Sodium.*Above normal22 Dec 2026$/);
  expect(more.map((one) => one.textContent)).toEqual(['And 1 more value outside the normal range']);
  expect(next.getByRole('link', { name: 'Start the visit' })).toHaveAttribute('href', '/visits/new?appointment=a3');
  expect(next.getByRole('link', { name: 'Open the record' })).toHaveAttribute('href', '/records/x3');
});

it('says that a visit goes on while its time isn’t over', async () => {
  vi.setSystemTime(Date.parse('2026-12-24T14:10:00Z'));
  await show();

  expect(appointments()[2]).toHaveTextContent(/NowVisitMark as done$/);
  expect(within(screen.getByRole('region', { name: 'Ingrid Solberg' })).getByText('Now, since 14:00')).toBeInTheDocument();
});

it('shows who is next even when the record can’t be read, and says what is missing', async () => {
  await show({ 'POST /graphql': (asked) => (asked.includes('query Record') ? { status: 503 } : named(asked)) });

  const next = within(screen.getByRole('region', { name: 'Ingrid Solberg' }));
  expect(next.queryByRole('listitem')).not.toBeInTheDocument();
  expect(next.getByText(/^The lab values can’t be shown right now/)).toBeInTheDocument();
  expect(next.getByRole('link', { name: 'Start the visit' })).toBeInTheDocument();
});

it('confirms and completes, and says why when it is refused', async () => {
  await show();

  await userEvent.click(screen.getByRole('button', { name: /^Mark as done: 10:00, Omar Haddad$/ }));
  expect(takeStep).toHaveBeenCalledWith('a2', 'complete', null, expect.anything());
  vi.mocked(takeStep).mockResolvedValue({ status: 409, detail: 'It was cancelled meanwhile', correlationId: null });
  await userEvent.click(screen.getByRole('button', { name: /^Confirm: 17:00, / }));

  expect(takeStep).toHaveBeenLastCalledWith('a6', 'confirm', null, expect.anything());
  expect(await within(appointments()[5] as HTMLElement).findByRole('alert')).toHaveTextContent('It was cancelled meanwhile');
});

it('counts what else waits', async () => {
  await show();

  expect(shortcuts()).toEqual([
    ['33 tests wait for the laboratory', '/laboratory'],
    ['55 new messages', '/chat'],
    ['11 visit isn’t finished', '/visits/new?appointment=a2'],
  ]);
});

it('counts in Arabic', async () => {
  reader.language = 'ar';
  await show();

  const [tests, messages, open] = screen.getAllByRole('navigation').at(-1)?.querySelectorAll('a') ?? [];
  expect(tests).toHaveTextContent('تحاليل في انتظار المختبر');
  expect(messages).toHaveTextContent('رسائل جديدة');
  expect(open).toHaveTextContent('زيارة لم تنته');
});

it('shows the appointments when the laboratory and the chat are down, and the other way round', async () => {
  await show({ 'GET /api/v1/lab-orders/waiting': { status: 503 }, 'GET /api/v1/chat/rooms': { status: 503 } });
  expect(appointments()).toHaveLength(6);
  expect(shortcuts()).toHaveLength(1);
  await gateway.server.close();
  document.body.innerHTML = '';

  await show({ [DAY]: { status: 503 } });
  expect(screen.getByRole('alert')).toBeInTheDocument();
  expect(shortcuts()).toHaveLength(2);
});

it('goes to another day, where nobody is next', async () => {
  const slot = { slotStart: '2026-12-28T09:00:00Z', slotEnd: '2026-12-28T09:30:00Z' };
  await show({ [DAY]: pageOf([booked('a9', 'x1', '09:00', 'CONFIRMED', slot)]) }, '2026-12-28');

  expect(gateway.asked().some((one) => one.includes('date=2026-12-28'))).toBe(true);
  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Monday 28 December');
  const days = within(screen.getByRole('navigation', { name: 'Days' })).getAllByRole('link');
  expect(days.map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
    ['Day before', '/today?day=2026-12-27'],
    ['Today', '/today'],
    ['Day after', '/today?day=2026-12-29'],
  ]);
  expect(appointments()[0]).toHaveTextContent(/Confirmed$/);
  expect(screen.queryByRole('region')).not.toBeInTheDocument();
});

it('says so on a day without appointments', async () => {
  await show({ [DAY]: pageOf([]) });

  expect(screen.getByText('No appointments on this day.')).toBeInTheDocument();
});

it('doesn’t exist for a login without a practitioner', async () => {
  await expect(show({ 'GET /api/v1/identity/me': me() })).rejects.toThrow(/NEXT_HTTP_ERROR_FALLBACK;404|NEXT_NOT_FOUND/);
});
