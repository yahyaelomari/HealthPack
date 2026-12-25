// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf, redirectOf } from '../../../../../test/gateway';
import { renderPage, screen } from '../../../../../test/react';
import { startVisit } from '../actions';
import NewVisit from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('../actions', () => ({ startVisit: vi.fn() }));

const happened = (id: string, kind: string, status: string, happenedAt: string) => ({
  id,
  kind,
  encounterId: id,
  happenedAt,
  visitType: null,
  status,
  text: null,
  value: null,
  unit: null,
  practitioner: null,
});
const RECORD = {
  id: 'x1',
  mrn: 'P-1',
  firstName: 'Pat',
  lastName: 'Jones',
  birthDate: '1990-05-17',
  deceasedOn: null,
  closed: false,
  upcomingAppointments: [],
  prescriptions: [],
  labValues: [],
  timeline: [
    happened('e3', 'VISIT', 'CANCELLED', '2026-12-20T09:00:00Z'),
    happened('e2', 'VISIT', 'FINISHED', '2026-11-05T09:00:00Z'),
    happened('e1', 'VISIT', 'FINISHED', '2026-08-07T09:00:00Z'),
  ],
};

async function open(query: Record<string, string>, routes: Parameters<typeof gatewayWith>[0] = {}) {
  gateway = await gatewayWith({ 'POST /graphql': { body: { data: { patient: RECORD } } }, ...routes });
  return NewVisit({ params: Promise.resolve({}), searchParams: Promise.resolve(query) });
}

beforeEach(() => {
  vi.mocked(startVisit).mockReset().mockResolvedValue(null);
  vi.useFakeTimers({ toFake: ['Date'], now: Date.parse('2026-12-24T12:00:00Z') });
});
afterEach(async () => {
  vi.useRealTimers();
  await gateway.server.close();
});

it('says who the patient is and when they were here, and starts the visit that was chosen', async () => {
  await renderPage(open({ patient: 'x1' }));

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Visit of Pat Jones');
  expect(screen.getByText('36 years old. Last here on Thursday 5 November')).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Back to the record' })).toHaveAttribute('href', '/records/x1');
  expect(screen.getAllByRole('radio')).toHaveLength(4);
  expect(screen.getByRole('radio', { name: 'At the clinic' })).toBeChecked();
  await userEvent.click(screen.getByRole('radio', { name: 'By video or phone' }));
  await userEvent.type(screen.getByLabelText('Why'), 'Cough');
  await userEvent.click(screen.getByRole('button', { name: 'Start the visit' }));

  const [of, sent] = vi.mocked(startVisit).mock.calls[0] ?? [];
  expect([of, sent?.get('type'), sent?.get('reason')]).toEqual([{ patientId: 'x1' }, 'VIRTUAL', 'Cough']);
});

it('belongs to the appointment, with its reason, and keeps everything when it is refused', async () => {
  vi.mocked(startVisit).mockResolvedValue({ status: 409, detail: 'The record is closed', correlationId: null });
  await renderPage(
    open(
      { appointment: 'a1' },
      {
        'GET /api/v1/appointments/a1': { body: { id: 'a1', patientId: 'x1', reason: 'Back pain' } },
        'GET /api/v1/encounters': pageOf([]),
      },
    ),
  );
  await userEvent.click(screen.getByRole('radio', { name: 'Emergency' }));

  await userEvent.click(screen.getByRole('button', { name: 'Start the visit' }));

  expect(await screen.findByRole('alert')).toHaveTextContent('The record is closed');
  expect(vi.mocked(startVisit).mock.calls[0]?.[0]).toEqual({ appointmentId: 'a1' });
  expect(screen.getByLabelText('Why')).toHaveValue('Back pain');
  expect(screen.getByRole('radio', { name: 'Emergency' })).toBeChecked();
});

it('can start without the record', async () => {
  await renderPage(open({ patient: 'x1' }, { 'POST /graphql': { status: 503 } }));

  expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Visit of a patient whose name can’t be shown right now');
  expect(screen.getByRole('button', { name: 'Start the visit' })).toBeEnabled();
});

it('goes to the visit that is there already', async () => {
  const running = open(
    { appointment: 'a1' },
    {
      'GET /api/v1/appointments/a1': { body: { id: 'a1', patientId: 'x1', reason: null } },
      'GET /api/v1/encounters': pageOf([{ id: 'e7', appointmentId: 'a1', status: 'IN_PROGRESS' }]),
    },
  );

  expect(await redirectOf(running)).toBe('/visits/e7');
});
