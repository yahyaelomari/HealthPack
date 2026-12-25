// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { renderPage, screen, within } from '../../../../../test/react';
import { gatewayWith, me } from '../../../../../test/gateway';
import OwnRecord from '../../record/page';
import Record from './page';
import ValueOverTime from './values/[code]/page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
// It has tests of its own. Here it matters whose record it listens to
vi.mock('@/components/live-record', () => ({
  LiveRecord: ({ patientId }: { patientId: string }) => <p>Listens to {patientId}</p>,
}));

afterEach(() => gateway.server.close());

const patient = {
  id: 'x1',
  mrn: 'P-2026-000117',
  firstName: 'Pat',
  lastName: 'Jones',
  birthDate: '1990-05-17',
  deceasedOn: null,
  closed: false,
  upcomingAppointments: [
    { id: 'a1', startsAt: '2026-12-28T09:00:00Z', reason: 'Check-up', practitioner: { fullName: 'Dr Lena Moreau' } },
  ],
  prescriptions: [
    { id: 'r1', display: 'lisinopril 10 MG', dosage: '1 tablet', refillsLeft: 1, supplyUntil: '2027-01-15T00:00:00Z' },
    { id: 'r2', display: 'metformin 500 MG', dosage: '2 tablets', refillsLeft: 0, supplyUntil: null },
  ],
  labValues: [
    {
      labOrderId: 'o1',
      code: '2823-3',
      display: 'Potassium',
      value: '6.90',
      unit: 'mmol/L',
      referenceLow: '3.5',
      referenceHigh: '5.1',
      flag: 'CRITICAL_HIGH',
      measuredAt: '2026-12-22T10:00:00Z',
    },
  ],
  timeline: [
    {
      id: 'e1',
      kind: 'VISIT',
      encounterId: 'e1',
      happenedAt: '2026-12-22T09:30:00Z',
      visitType: 'AMBULATORY',
      status: 'FINISHED',
      text: 'Cough',
      value: null,
      unit: null,
      practitioner: { fullName: 'Dr Lena Moreau' },
    },
  ],
};

const answering = (over: object = {}, errors: object[] = []) =>
  gatewayWith({
    'GET /api/v1/identity/me': me(),
    'POST /graphql': { body: { data: { patient: { ...patient, ...over } }, errors } },
  });
const part = (name: string) => within(screen.getByRole('region', { name }));
const params = (more: object = {}) => ({
  params: Promise.resolve({ id: 'x1', code: '2823-3', ...more }),
  searchParams: Promise.resolve({}),
});

it('shows a practitioner everything on one page, and where to go on', async () => {
  gateway = await answering();

  await renderPage(Record(params()));

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Pat Jones');
  expect(screen.getByText(/^Born/)).toHaveTextContent(/^Born 17 May 1990, \d+ years old\. Record P-2026-000117$/);
  expect(screen.getByText('Record a death')).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Start a visit' })).toHaveAttribute('href', '/visits/new?patient=x1');
  const values = part('Lab values');
  expect(values.getByRole('link', { name: 'Potassium' })).toHaveAttribute('href', '/records/x1/values/2823-3');
  expect(values.getByText('Far above normal')).toBeInTheDocument();
  expect(values.getByText(/Normal: 3.5 to 5.1/)).toBeInTheDocument();
  const [lisinopril, metformin] = part('Drugs taken now').getAllByRole('listitem');
  expect(lisinopril).toHaveTextContent(/^lisinopril 10 MG.*Lasts until .*15 January.*1 refill left$/);
  expect(metformin).toHaveTextContent(/^metformin 500 MG.*Not picked up yet.*No refills left$/);
  expect(part('Coming up').getByText(/Dr Lena Moreau/)).toBeInTheDocument();
  expect(part('What happened lately').getByRole('link')).toHaveAttribute('href', '/visits/e1');
  expect(screen.getByText('Listens to x1')).toBeInTheDocument();
});

it.each([
  { what: 'died', over: { deceasedOn: '2026-12-03' }, says: 'Died on 3 Dec 2026, 36 years old. Nothing new can be recorded.' },
  { what: 'left', over: {}, says: 'This record is closed. Nothing new can be recorded.' },
])('starts no visit for a patient who $what, and still shows the record', async ({ over, says }) => {
  gateway = await answering({ closed: true, ...over });

  await renderPage(Record(params()));

  expect(screen.getByText(says)).toBeInTheDocument();
  expect(screen.queryByRole('link', { name: 'Start a visit' })).not.toBeInTheDocument();
  expect(screen.queryAllByText('Record a death')).toHaveLength('deceasedOn' in over ? 0 : 1);
  expect(part('Lab values').getByRole('link', { name: 'Potassium' })).toBeInTheDocument();
});

it('shows the patient the same, without what only a practitioner can open', async () => {
  gateway = await answering();

  await renderPage(OwnRecord());

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Your record');
  expect(part('Lab values').getByRole('link')).toHaveAttribute('href', '/results/values/2823-3');
  expect(part('What happened lately').queryByRole('link')).not.toBeInTheDocument();
  expect(screen.queryByRole('link', { name: 'Start a visit' })).not.toBeInTheDocument();
  expect(screen.getByText('Listens to x1')).toBeInTheDocument();
});

it('shows the rest when one part is missing, and says so when a part is empty', async () => {
  gateway = await answering({ labValues: null, prescriptions: [] }, [
    { message: 'Lab results can’t be read right now', path: ['patient', 'labValues'] },
  ]);

  await renderPage(Record(params()));

  expect(part('Lab values').getByRole('alert')).toHaveTextContent('Lab results can’t be read right now');
  expect(part('Drugs taken now').getByText('None.')).toBeInTheDocument();
  expect(part('Coming up').getByText(/Check-up/)).toBeInTheDocument();
});

it('shows a practitioner one value over time', async () => {
  gateway = await gatewayWith({
    'GET /api/v1/lab-results': { body: { content: [], page: { size: 100, number: 0, totalElements: 0, totalPages: 0 } } },
  });

  await renderPage(ValueOverTime(params()));

  expect(screen.getByRole('link', { name: 'Back to the record' })).toHaveAttribute('href', '/records/x1');
  expect(gateway.asked()[0]).toContain('patientId=x1&code=2823-3');
});

it('is nothing for a login without a patient', async () => {
  gateway = await gatewayWith({ 'GET /api/v1/identity/me': me({ roles: ['ADMIN'], patientId: null }) });

  await renderPage(OwnRecord());

  expect(screen.getByRole('heading')).toHaveTextContent('This page is for patients');
});
