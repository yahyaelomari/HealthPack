import { revalidatePath } from 'next/cache';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf, redirectOf } from '../../../../test/gateway';
import {
  cancelPrescription,
  cancelTest,
  cancelVisit,
  diagnose,
  finishVisit,
  measure,
  orderTest,
  prescribe,
  resolve,
  startVisit,
} from './actions';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));

const NOW = '2026-12-23T10:00:00.000Z';
const DOCTOR = me({ roles: ['PRACTITIONER'], patientId: null, practitionerId: 'p1' });
const DONE = { body: { id: 'x' } };

function form(values: Record<string, string>) {
  const data = new FormData();
  Object.entries(values).forEach(([name, value]) => data.set(name, value));
  return data;
}

const sent = () => gateway.server.received.filter(({ body }) => body !== '').map(({ body }) => JSON.parse(body));

beforeEach(() => {
  vi.mocked(revalidatePath).mockReset();
  vi.useFakeTimers({ toFake: ['Date'], now: Date.parse(NOW) });
});
afterEach(async () => {
  vi.useRealTimers();
  await gateway.server.close();
});

describe('starting a visit', () => {
  const booked = { body: { id: 'a1', patientId: 'x1', practitionerId: 'p1' } };
  const encounters = (...content: object[]) => pageOf(content);

  it('belongs to the appointment and to whoever is logged in', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/me': DOCTOR,
      'GET /api/v1/appointments/a1': booked,
      'GET /api/v1/encounters': encounters({ id: 'e0', appointmentId: 'a1', status: 'CANCELLED' }),
      'POST /api/v1/encounters': { body: { id: 'e1' } },
    });

    const to = await redirectOf(startVisit({ appointmentId: 'a1' }, form({ type: 'VIRTUAL', reason: ' Cough ' })));

    expect(to).toBe('/visits/e1');
    expect(sent()).toEqual([
      { patientId: 'x1', practitionerId: 'p1', appointmentId: 'a1', type: 'VIRTUAL', startedAt: NOW, reason: 'Cough' },
    ]);
  });

  it('goes to the visit that is there already', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/me': DOCTOR,
      'GET /api/v1/appointments/a1': booked,
      'GET /api/v1/encounters': encounters({ id: 'e7', appointmentId: 'a1', status: 'IN_PROGRESS' }),
    });

    expect(await redirectOf(startVisit({ appointmentId: 'a1' }, form({ type: 'AMBULATORY' })))).toBe('/visits/e7');
    expect(sent()).toEqual([]);
  });

  it('goes to the visit that somebody started a moment earlier', async () => {
    let asked = 0;
    gateway = await gatewayWith({
      'GET /api/v1/identity/me': DOCTOR,
      'GET /api/v1/appointments/a1': booked,
      'GET /api/v1/encounters': () =>
        encounters(...(asked++ === 0 ? [] : [{ id: 'e8', appointmentId: 'a1', status: 'IN_PROGRESS' }])),
      'POST /api/v1/encounters': { status: 409, body: { detail: 'Appointment a1 already has a visit' } },
    });

    expect(await redirectOf(startVisit({ appointmentId: 'a1' }, form({ type: 'AMBULATORY' })))).toBe('/visits/e8');
  });

  it('says so when the patient’s record is closed', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/me': DOCTOR,
      'GET /api/v1/appointments/a1': booked,
      'GET /api/v1/encounters': encounters(),
      'POST /api/v1/encounters': { status: 409, body: { detail: 'Patient x1 is no longer active' } },
    });

    expect(await startVisit({ appointmentId: 'a1' }, form({ type: 'AMBULATORY' }))).toMatchObject({
      detail: 'This patient’s record is no longer active.',
    });
  });

  it('starts nothing while nobody can say whether there is one', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/me': DOCTOR,
      'GET /api/v1/appointments/a1': booked,
      'GET /api/v1/encounters': { status: 503 },
    });

    expect(await startVisit({ appointmentId: 'a1' }, form({ type: 'AMBULATORY' }))).toMatchObject({ status: 503 });
    expect(sent()).toEqual([]);
  });

  it('works for somebody without an appointment', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/me': DOCTOR,
      'POST /api/v1/encounters': { body: { id: 'e2' } },
    });

    expect(await redirectOf(startVisit({ patientId: 'x2' }, form({ type: 'EMERGENCY', reason: '' })))).toBe('/visits/e2');
    expect(sent()).toEqual([{ patientId: 'x2', practitionerId: 'p1', type: 'EMERGENCY', startedAt: NOW }]);
  });

  it('is only for a practitioner', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/identity/me': me() });

    expect(await startVisit({ patientId: 'x2' }, form({ type: 'EMERGENCY' }))).toMatchObject({ status: 403 });
  });
});

describe('during a visit', () => {
  it('everything is saved with its code and the time', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/encounters/e1/observations': DONE,
      'POST /api/v1/encounters/e1/conditions': DONE,
      'POST /api/v1/conditions/c1/resolve': DONE,
      'POST /api/v1/lab-orders': DONE,
      'POST /api/v1/lab-orders/o1/cancel': DONE,
      'POST /api/v1/prescriptions/r1/cancel': DONE,
      'POST /api/v1/encounters/e1/cancel': DONE,
    });

    const answers = [
      await measure('e1', form({ code: '8867-4', value: '72.5', unit: '/min' })),
      await diagnose('e1', form({ code: 'I10', onsetDate: '' })),
      await diagnose('e1', form({ code: 'I10', onsetDate: '2020-01-01' })),
      await resolve('c1'),
      await orderTest('e1', form({ code: '24321-2', priority: 'URGENT' })),
      await cancelTest('o1', form({ reason: 'Done elsewhere' })),
      await cancelPrescription('r1', form({ reason: 'Cough' })),
      await cancelVisit('e1', form({ reason: 'Nobody came' })),
    ];

    expect(answers.every((answer) => answer === null)).toBe(true);
    expect(revalidatePath).toHaveBeenCalledTimes(8);
    expect(sent()).toEqual([
      { code: '8867-4', value: 72.5, unit: '/min', recordedAt: NOW },
      { code: 'I10', recordedAt: NOW },
      { code: 'I10', onsetDate: '2020-01-01', recordedAt: NOW },
      { encounterId: 'e1', code: '24321-2', priority: 'URGENT' },
      { reason: 'Done elsewhere' },
      { reason: 'Cough' },
      { reason: 'Nobody came' },
    ]);
  });

  it('a refusal comes back in the words of the service', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/encounters/e1/conditions': { status: 409, body: { detail: 'The visit is closed' } },
    });

    expect(await diagnose('e1', form({ code: 'I10' }))).toMatchObject({ detail: 'The visit is closed' });
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});

describe('a lost answer', () => {
  it('shows the visit again, because what was sent may be saved', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/encounters/e1/observations': { status: 503 },
      'POST /api/v1/encounters/e1/conditions': { status: 400, body: { detail: 'unknown code' } },
    });

    expect(await measure('e1', form({ code: '8867-4', value: '72', unit: '/min' }))).toMatchObject({ status: 503 });
    expect(revalidatePath).toHaveBeenCalledWith('/visits', 'layout');

    vi.mocked(revalidatePath).mockReset();
    expect(await diagnose('e1', form({ code: 'nonsense' }))).toMatchObject({ status: 400 });
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});

describe('prescribing', () => {
  const drug = { code: '312950', dosage: '1 tablet', quantity: '10', daysSupply: '30', refills: '0', overrideReason: '' };

  it('gives back the warnings', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/prescriptions': { body: { display: 'sildenafil 50 MG', warnings: [{ severity: 'MAJOR' }] } },
    });

    expect(await prescribe('e1', form(drug))).toEqual({
      prescribed: 'sildenafil 50 MG',
      warnings: [{ severity: 'MAJOR' }],
    });
    expect(sent()).toEqual([
      { encounterId: 'e1', code: '312950', dosage: '1 tablet', quantity: 10, daysSupply: 30, refills: 0, overrideReason: null },
    ]);
  });

  it('says which drugs the reason is about', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/prescriptions': { body: { display: 'sildenafil 50 MG', warnings: [] } } });
    const inSpiteOfTwo = form({ ...drug, overrideReason: 'Both were stopped' });
    inSpiteOfTwo.append('overrideDrugs', '198039');
    inSpiteOfTwo.append('overrideDrugs', '855332');

    await prescribe('e1', inSpiteOfTwo);

    expect(sent()).toMatchObject([{ overrideReason: 'Both were stopped', overrideDrugs: ['198039', '855332'] }]);
  });

  it('gives back what the drug must not be taken with', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/prescriptions': { status: 422, body: { detail: 'no', interactions: [{ severity: 'CONTRAINDICATED' }] } },
    });

    expect(await prescribe('e1', form(drug))).toMatchObject({
      prescribed: null,
      problem: { status: 422 },
      interactions: [{ severity: 'CONTRAINDICATED' }],
    });
  });

  it.each([{ status: 503 }, { status: 400, body: { detail: 'no', interactions: 'x' } }])(
    'invents no interaction for %o',
    async (refusal) => {
      gateway = await gatewayWith({ 'POST /api/v1/prescriptions': refusal });

      expect(await prescribe('e1', form(drug))).toMatchObject({ prescribed: null, interactions: [] });
    },
  );
});

describe('finishing a visit', () => {
  it('also completes its appointment', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/encounters/e1/finish': { body: { id: 'e1', appointmentId: 'a1' } },
      'POST /api/v1/appointments/a1/complete': DONE,
    });

    expect(await redirectOf(finishVisit('e1'))).toBe('/today');
    expect(gateway.asked()).toEqual(['POST /api/v1/encounters/e1/finish', 'POST /api/v1/appointments/a1/complete']);
  });

  it('counts even when the appointment can’t be completed', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/encounters/e1/finish': { body: { id: 'e1', appointmentId: 'a1' } },
      'POST /api/v1/appointments/a1/complete': { status: 503 },
    });

    expect(await redirectOf(finishVisit('e1'))).toBe('/today');
  });

  it('stays on the page when it is refused', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/encounters/e1/finish': { status: 409, body: { detail: 'Closed' } } });

    expect(await finishVisit('e1')).toMatchObject({ status: 409, detail: 'Closed' });
  });
});
