import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith, patientsNamed } from '../../../test/gateway';
import { dangerousIn } from './lab-alert-action';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway.server.close());

const value = (id: string, display: string, amount: number, flag: string) => ({ id, display, value: amount, unit: 'mmol/L', flag });

it('names the patient and only the dangerous values', async () => {
  gateway = await gatewayWith({
    'GET /api/v1/lab-orders/o1': { body: { id: 'o1', patientId: 'x1' } },
    'GET /api/v1/lab-orders/o1/results': {
      body: [value('v1', 'Potassium', 6.8, 'CRITICAL_HIGH'), value('v2', 'Sodium', 141, 'NORMAL'), value('v3', 'Calcium', 2.7, 'HIGH')],
    },
    'POST /graphql': patientsNamed({ x1: 'Pat Jones' }),
  });

  expect(await dangerousIn('o1')).toEqual({
    patientName: 'Pat Jones',
    values: [{ id: 'v1', name: 'Potassium', measured: '6.8 mmol/L', meaning: 'far above normal' }],
  });
});

it('has no details when lab-service does not answer', async () => {
  gateway = await gatewayWith({ 'GET /api/v1/lab-orders/o1': { status: 503 } });

  expect(await dangerousIn('o1')).toBeNull();
});
