// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { findConcepts } from '@/lib/concepts';
import { renderPage, screen, within } from '../../../../../test/react';
import { gatewayWith, pageOf, patientsNamed } from '../../../../../test/gateway';
import { cancelTest, finishVisit, measure, resolve } from '../actions';
import Visit from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('@/lib/concepts', () => ({ findConcepts: vi.fn() }));
vi.mock('../actions', () => ({
  cancelPrescription: vi.fn(),
  cancelTest: vi.fn(),
  cancelVisit: vi.fn(),
  diagnose: vi.fn(),
  finishVisit: vi.fn(),
  measure: vi.fn(),
  orderTest: vi.fn(),
  prescribe: vi.fn(),
  resolve: vi.fn(),
}));

const order = { id: 'o1', encounterId: 'e1', display: 'Blood count', priority: 'URGENT', status: 'ORDERED', cancelReason: null };
const prescription = {
  id: 'r1',
  encounterId: 'e1',
  display: 'lisinopril 10 MG',
  dosage: '1 tablet each morning',
  quantity: 30,
  daysSupply: 30,
  refills: 1,
  status: 'ACTIVE',
  overrideReason: null,
  cancelReason: null,
};

async function show(status: string, changed: Parameters<typeof gatewayWith>[0] = {}) {
  gateway = await gatewayWith({
    'GET /api/v1/encounters/e1': {
      body: { id: 'e1', patientId: 'x1', type: 'AMBULATORY', status, startedAt: '2026-12-23T10:00:00Z', reason: 'Cough' },
    },
    'POST /graphql': patientsNamed({ x1: 'Pat Jones' }),
    'GET /api/v1/encounters/e1/observations': { body: [{ id: 'v1', display: 'Heart rate', value: 72, unit: '/min' }] },
    'GET /api/v1/encounters/e1/conditions': {
      body: [{ id: 'c1', display: 'Essential hypertension', clinicalStatus: 'ACTIVE', onsetDate: '2020-01-31' }],
    },
    'GET /api/v1/lab-orders': pageOf([order, { ...order, id: 'o2', encounterId: 'e0', display: 'Of another visit' }]),
    'GET /api/v1/prescriptions': pageOf([prescription]),
    ...changed,
  });
  await renderPage(Visit({ params: Promise.resolve({ id: 'e1' }), searchParams: Promise.resolve({}) }));
}

const part = (name: string) => within(screen.getByRole('region', { name }));

beforeEach(() => {
  [cancelTest, finishVisit, measure, resolve].forEach((action) => vi.mocked(action).mockReset().mockResolvedValue(null));
});
afterEach(() => gateway.server.close());

it('shows what was written down in this visit, and nothing of another one', async () => {
  await show('IN_PROGRESS');

  expect(screen.getByRole('heading', { name: 'Pat Jones' })).toBeInTheDocument();
  expect(part('Measurements').getByRole('listitem')).toHaveTextContent('Heart rate72 /min');
  expect(part('Diagnoses').getByText('since 31 Jan 2020')).toBeInTheDocument();
  expect(part('Lab tests').getByText('Blood count')).toBeInTheDocument();
  expect(screen.queryByText('Of another visit')).not.toBeInTheDocument();
  expect(part('Prescriptions').getByRole('listitem')).toHaveTextContent('1 tablet each morning. 30 for 30 days, 1 refill');
});

it('adds a measurement with its usual unit, and starts empty again', async () => {
  vi.mocked(findConcepts).mockResolvedValue({ ok: true, data: [{ code: '8867-4', display: 'Heart rate', unit: '/min' }] });
  await show('IN_PROGRESS');
  const here = part('Measurements');
  await userEvent.type(here.getByRole('combobox', { name: 'What' }), 'heart');
  await userEvent.click(await here.findByRole('option'));
  expect(here.queryByLabelText('Unit')).not.toBeInTheDocument();
  await userEvent.type(here.getByLabelText('Value in /min'), '72.5');

  await userEvent.click(here.getByRole('button', { name: 'Record it' }));

  const [id, sent] = vi.mocked(measure).mock.calls[0] ?? [];
  expect([id, sent?.get('code'), sent?.get('value'), sent?.get('unit')]).toEqual(['e1', '8867-4', '72.5', '/min']);
  await vi.waitFor(() => expect(here.getByLabelText('Value')).toHaveValue(null));
});

it('keeps what was typed when it is refused', async () => {
  vi.mocked(cancelTest).mockResolvedValue({ status: 409, detail: 'The results are here already', correlationId: null });
  await show('IN_PROGRESS');
  const here = part('Lab tests');
  await userEvent.click(here.getByLabelText('Cancel: Blood count'));
  await userEvent.type(here.getByLabelText('Why is the test not needed?'), 'Done elsewhere');

  await userEvent.click(here.getByRole('button', { name: 'Cancel the test' }));

  expect(await here.findByRole('alert')).toHaveTextContent('The results are here already');
  expect(here.getByLabelText('Why is the test not needed?')).toHaveValue('Done elsewhere');
});

it('ends a diagnosis and the visit', async () => {
  await show('IN_PROGRESS');

  await userEvent.click(screen.getByRole('button', { name: 'It is over: Essential hypertension' }));
  await userEvent.click(screen.getByRole('button', { name: 'Finish the visit' }));

  expect(resolve).toHaveBeenCalledWith('c1');
  expect(finishVisit).toHaveBeenCalledWith('e1');
});

it('can only be read once it is finished', async () => {
  await show('FINISHED', { 'GET /api/v1/encounters/e1/observations': { body: [] } });

  expect(screen.getByText('Nothing measured.')).toBeInTheDocument();
  expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /Finish|Record|Add|Order|Prescribe$/ })).not.toBeInTheDocument();
});

it('shows the rest when one service is down', async () => {
  await show('IN_PROGRESS', { 'GET /api/v1/lab-orders': { status: 503 } });

  expect(part('Lab tests').getByRole('alert')).toBeInTheDocument();
  expect(part('Measurements').getByRole('listitem')).toHaveTextContent('Heart rate72 /min');
});

it('says so when there is no such visit', async () => {
  await show('IN_PROGRESS', { 'GET /api/v1/encounters/e1': { status: 404 } });

  expect(screen.getByRole('alert')).toHaveTextContent('This does not exist');
});
