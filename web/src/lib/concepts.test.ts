import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../test/gateway';
import { findConcepts } from './concepts';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway.server.close());

const HYPERTENSION = { code: 'I10', display: 'Essential hypertension', unit: null };

it('asks bff-graphql as the person who is logged in', async () => {
  gateway = await gatewayWith({ 'POST /graphql': { body: { data: { concepts: [HYPERTENSION] } } } });

  expect(await findConcepts('DIAGNOSIS', 'hyper')).toEqual({ ok: true, data: [HYPERTENSION] });
  const [request] = gateway.server.received;
  expect(request?.headers.authorization).toBe('Bearer t');
  expect(JSON.parse(request?.body ?? '')).toMatchObject({ variables: { category: 'DIAGNOSIS', text: 'hyper' } });
});

it('finds panels and single values for the laboratory with one request', async () => {
  const panel = { code: '24321-2', display: 'Basic metabolic panel', unit: null };
  const single = { code: '2823-3', display: 'Potassium', unit: 'mmol/L' };
  gateway = await gatewayWith({ 'POST /graphql': { body: { data: { panels: [panel], single: [single] } } } });

  expect(await findConcepts('LAB_TEST', 'po')).toEqual({ ok: true, data: [panel, single] });
  expect(gateway.server.received).toHaveLength(1);
});

it.each([
  [{ body: { data: null, errors: [{ message: 'Only for practitioners', extensions: { classification: 'FORBIDDEN' } }] } }, 'Only for practitioners'],
  [{ body: { errors: [] } }, 'Something went wrong on our side. Please try again.'],
  [{ status: 503 }, 'A part of HealthPack does not answer right now. Please try again in a moment.'],
])('turns %o into a problem', async (reply, detail) => {
  gateway = await gatewayWith({ 'POST /graphql': reply });

  expect(await findConcepts('DRUG', 'aspirin')).toMatchObject({ ok: false, problem: { detail } });
});
