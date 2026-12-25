import { NextRequest } from 'next/server';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { CookieJar } from '../../test/cookies';
import { redirectOf } from '../../test/gateway';
import { be, DOE, ELENA, form, good, MORNING, pass, PAT, visit } from '../../test/preview';
import { cancel, move } from '@/app/(signed-in)/appointments/actions';
import { book, hold } from '@/app/(signed-in)/book/actions';
import { handOut, openPrescriptions } from '@/app/(signed-in)/pharmacy-actions';
import { decideAboutAssistant } from '@/app/(signed-in)/privacy/actions';
import { cancelTest, diagnose, finishVisit, measure, orderTest, prescribe, startVisit } from '@/app/(signed-in)/visits/actions';
import { takeStep } from '@/app/(signed-in)/visit-steps';
import { POST as startOver } from '@/app/login/start-over/route';
import { GET as logIn } from '@/app/login/route';
import { appointment, appointmentsOf, freeWeek, nextAppointment, practitioners } from '@/lib/appointments';
import { findConcepts } from '@/lib/concepts';
import { courseOf, labOrdersOf, labReport } from '@/lib/lab';
import { me } from '@/lib/me';
import { dayOf } from '@/lib/practice';
import { prescriptionsOf } from '@/lib/prescriptions';
import { recordOf } from '@/lib/record';
import { clinicTimes } from '@/lib/times';
import { visitRecord } from '@/lib/visits';

const jar = vi.hoisted(() => ({ current: undefined as unknown }));
vi.mock('next/headers', () => ({ cookies: async () => jar.current }));
vi.mock('next/cache', () => ({ revalidatePath: () => undefined }));

const times = clinicTimes('UTC', 'en-GB', MORNING);

let cookies: CookieJar;
const become = (username: string) => be(username, cookies);

beforeEach(async () => {
  cookies = await visit('pat.jones');
  jar.current = cookies;
});

afterEach(() => vi.useRealTimers());

async function firstFree(week = '2026-12-24') {
  const { days } = good(await freeWeek(DOE, week, times));
  const slot = days.flatMap(({ slots }) => slots)[0];
  if (!slot) {
    throw new Error('nothing is free');
  }
  return slot;
}

async function openVisitOf(patientId: string) {
  await become('dr.doe');
  const path = await redirectOf(startVisit({ patientId }, form({ type: 'AMBULATORY', reason: 'Tired' })));
  return path.replace('/visits/', '');
}

describe('who comes', () => {
  it('is who they chose to be', async () => {
    expect(good(await me())).toMatchObject({ username: 'pat.jones', roles: ['PATIENT'], patientId: PAT });
    await become('sam.lee');
    expect(good(await me())).toMatchObject({ roles: ['PHARMACIST'], patientId: null });
  });

  it('has to be one of the people of the preview', async () => {
    const response = await logIn(new NextRequest('http://localhost:3030/login?as=somebody.else'));

    expect(response.headers.get('location')).toBe('http://localhost:3030/login/visitor');
    expect(response.cookies.getAll()).toEqual([]);
  });

  it('gets nothing without a login', async () => {
    cookies.values.clear();

    expect(await me()).toMatchObject({ ok: false, problem: { status: 401 } });
  });
});

describe('a patient', () => {
  it('finds a year of visits, values and drugs', async () => {
    const record = good(await recordOf(PAT));

    expect(record).toMatchObject({ firstName: 'Pat', closed: false });
    expect(good(record.upcomingAppointments).map(({ reason }) => reason)).toEqual(['Blood pressure check', 'First cardiology visit']);
    expect(good(record.labValues)).toContainEqual(expect.objectContaining({ code: '2823-3', value: '6.6', flag: 'CRITICAL_HIGH' }));
    expect(good(record.prescriptions).map(({ display }) => display)).toEqual(['amlodipine 5 MG Oral Tablet', 'lisinopril 10 MG Oral Tablet']);
    expect(good(record.timeline)).toHaveLength(10);
    expect(good(await courseOf(PAT, '2823-3')).map(({ value }) => value)).toEqual([6.6, 5.4, 4.7, 4.4, 4.1]);
    expect(good(await labOrdersOf(PAT, 0)).orders).toHaveLength(6);
    expect(good(await prescriptionsOf(PAT, 0)).prescriptions).toHaveLength(4);
  });

  it('books, moves and cancels, and still sees it on the next page', async () => {
    const slot = await firstFree();
    expect(good(await hold(DOE, slot)).expiresAt).toBe('2026-12-24T07:05:00.000Z');
    const path = await redirectOf(book(DOE, slot, form({ reason: 'Cough' })));
    const id = path.replace('/appointments/', '').replace('?new', '');

    expect(good(await nextAppointment(PAT))).toMatchObject({ id, reason: 'Cough', status: 'REQUESTED', practitionerName: 'Dr. Jamie Doe' });
    expect(await book(DOE, slot, form({}))).toMatchObject({ status: 409, detail: 'This time is no longer free. Please pick another one.' });

    const other = await firstFree('2026-12-28');
    expect(await move(id, 7, DOE, other)).toMatchObject({ status: 409 });
    expect(await redirectOf(move(id, 0, DOE, other))).toBe(`/appointments/${id}?moved`);
    expect(good(await appointment(id))).toMatchObject({ slotStart: other.start, version: 1 });

    expect(await cancel(id, null, form({ reason: ' ' }))).toMatchObject({ status: 400 });
    await redirectOf(cancel(id, null, form({ reason: 'Better' })));
    expect(good(await appointment(id))).toMatchObject({ status: 'CANCELLED', cancelReason: 'Better' });
    expect(good(await freeWeek(DOE, '2026-12-28', times)).days.flatMap(({ slots }) => slots)).toContainEqual(other);
  });

  it('can only book when somebody works', async () => {
    const night = { start: '2026-12-28T03:00:00.000Z', end: '2026-12-28T03:30:00.000Z' };

    expect(await hold(DOE, night)).toMatchObject({ ok: false, problem: { status: 409 } });
    const weekend = good(await freeWeek(DOE, '2026-12-26', times)).days.slice(0, 2);
    expect(weekend.map(({ slots }) => slots.length)).toEqual([0, 0]);
  });

  it('sees nobody else', async () => {
    expect(await recordOf(ELENA)).toMatchObject({ ok: false, problem: { status: 404 } });
    expect(await appointmentsOf(ELENA, 0)).toMatchObject({ ok: false, problem: { status: 404 } });
    expect(await openPrescriptions(ELENA)).toMatchObject({ ok: false, problem: { status: 404 } });
    expect(await dayOf(DOE, '2026-12-24')).toMatchObject({ ok: false, problem: { status: 403 } });
  });

  it('decides about the assistant', async () => {
    expect(await decideAboutAssistant(null, form({ decision: 'allow' }))).toBeNull();
    expect(await decideAboutAssistant(null, form({ decision: 'withdraw' }))).toBeNull();
  });

  it('starts over', async () => {
    await redirectOf(book(DOE, await firstFree(), form({ reason: 'Cough' })));
    expect(good(await appointmentsOf(PAT, 0)).appointments).toHaveLength(3);

    startOver()
      .cookies.getAll()
      .forEach(({ name }) => cookies.set(name, '', { maxAge: 0 }));

    expect(good(await appointmentsOf(PAT, 0)).appointments).toHaveLength(2);
  });
});

describe('a doctor', () => {
  it('sees what the patient booked, and brings it to an end', async () => {
    const slot = await firstFree();
    await redirectOf(book(DOE, slot, form({ reason: 'Cough' })));
    await become('dr.doe');

    const day = good(await dayOf(DOE, '2026-12-24'));
    expect(day.map(({ patientName }) => patientName)).toContain('Pat Jones');
    const booked = day.find(({ reason }) => reason === 'Cough');
    const id = booked?.id ?? '';
    expect(await takeStep(id, 'complete')).toMatchObject({ status: 409 });
    expect(await takeStep(id, 'confirm')).toBeNull();

    const visit = (await redirectOf(startVisit({ appointmentId: id }, form({ type: 'AMBULATORY' })))).replace('/visits/', '');
    expect(await redirectOf(startVisit({ appointmentId: id }, form({ type: 'AMBULATORY' })))).toBe(`/visits/${visit}`);
    expect(await measure(visit, form({ code: '8867-4', value: '71', unit: 'beats/min' }))).toBeNull();
    expect(await diagnose(visit, form({ code: 'R05.9' }))).toBeNull();
    expect(await diagnose(visit, form({ code: 'nonsense' }))).toMatchObject({ status: 400 });
    const record = good(await visitRecord(visit));
    expect(good(record.observations)).toMatchObject([{ display: 'Heart rate', value: 71 }]);
    expect(good(record.conditions)).toMatchObject([{ display: 'Cough, unspecified' }]);

    expect(await redirectOf(finishVisit(visit))).toBe('/today');
    expect(good(await appointment(id)).status).toBe('COMPLETED');
    expect(await measure(visit, form({ code: '8867-4', value: '71', unit: 'beats/min' }))).toMatchObject({ status: 409 });
  });

  it('gets an answer from the laboratory after a while, the first one dangerous', async () => {
    const visit = await openVisitOf(ELENA);
    const metabolic = form({ code: '24321-2', priority: 'URGENT' });
    expect(await orderTest(visit, metabolic)).toBeNull();
    expect(await orderTest(visit, metabolic)).toMatchObject({ status: 409 });
    const orderId = async () => good(good(await visitRecord(visit)).labOrders)[0]?.id ?? '';
    const id = await orderId();
    expect(good(await labReport(id)).values).toEqual([]);

    pass(31);
    const report = good(await labReport(id));
    expect(report.order.status).toBe('RESULTED');
    expect(report.values).toHaveLength(8);
    expect(report.values).toContainEqual(expect.objectContaining({ code: '2823-3', flag: 'CRITICAL_HIGH' }));
    expect(await cancelTest(id, form({ reason: 'Not needed' }))).toMatchObject({ status: 409 });

    // What comes later doesn't change what was there
    expect(await orderTest(visit, metabolic)).toBeNull();
    pass(31);
    expect(good(await labReport(id))).toEqual(report);
    const second = good(await labReport(await orderId()));
    expect(second.values).toContainEqual(expect.objectContaining({ code: '2823-3', flag: 'NORMAL' }));
  });

  it('is stopped before a dangerous pair of drugs, and can give a reason', async () => {
    const visit = await openVisitOf(ELENA);
    const sildenafil = good(await findConcepts('DRUG', 'sildenafil'))[0];
    const wanted = { code: sildenafil?.code ?? '', dosage: '1 tablet', quantity: '4', daysSupply: '30', refills: '0' };

    const refused = await prescribe(visit, form(wanted));
    expect(refused).toMatchObject({
      prescribed: null,
      problem: { status: 422 },
      interactions: [{ severity: 'CONTRAINDICATED', otherDrug: { display: 'nitroglycerin 0.4 MG Sublingual Tablet' } }],
    });

    const known = { overrideReason: 'Stopped the other one', overrideDrugs: '198039' };
    expect(await prescribe(visit, form({ ...wanted, ...known }))).toMatchObject({ prescribed: sildenafil?.display });
    expect(await prescribe(visit, form({ ...wanted, ...known }))).toMatchObject({ prescribed: null, problem: { status: 409 } });
  });

  it('finds codes by their words and by how they begin', async () => {
    await become('dr.doe');

    expect(good(await findConcepts('DIAGNOSIS', 'primary hypertension'))[0]).toEqual({ code: 'I10', display: 'Essential (primary) hypertension', unit: null });
    expect(good(await findConcepts('DIAGNOSIS', 'J0')).map(({ code }) => code)).toContain('J06.9');
    expect(good(await findConcepts('LAB_TEST', 'metabolic')).length).toBeGreaterThan(1);
    expect(await findConcepts('DRUG', 'x')).toMatchObject({ ok: false, problem: { status: 400 } });
  });
});

describe('a pharmacist', () => {
  it('hands out what is there, and nothing twice', async () => {
    await become('sam.lee');
    const [lisinopril, amlodipine] = good(await openPrescriptions(PAT));
    expect(amlodipine).toMatchObject({ timesDispensed: 0, refillsLeft: 2 });

    expect(await handOut(amlodipine?.id ?? '', 0, 'key-1')).toBeNull();
    expect(await handOut(amlodipine?.id ?? '', 0, 'key-2')).toMatchObject({ status: 409 });
    expect(await handOut(lisinopril?.id ?? '', 4, 'key-3')).toBeNull();

    const after = good(await openPrescriptions(PAT));
    expect(after.map(({ timesDispensed, refillsLeft }) => [timesDispensed, refillsLeft])).toEqual([[5, 2], [1, 2]]);
    await become('pat.jones');
    const { prescriptions } = good(await recordOf(PAT));
    expect(good(prescriptions)[0]).toMatchObject({ supplyUntil: '2027-01-23T07:00:00.000Z' });
  });
});

describe('what the browser keeps', () => {
  it('ends with a clear answer when it is full, and nothing is lost', async () => {
    // Nothing in it repeats, so it can't be made smaller
    const reason = () => Array.from({ length: 12 }, () => crypto.randomUUID()).join('');
    let booked = 0;
    let problem;
    for (const { id } of good(await practitioners())) {
      const { days } = good(await freeWeek(id, '2026-12-28', times));
      for (const slot of days.flatMap(({ slots }) => slots)) {
        problem ??= await book(id, slot, form({ reason: reason() })).catch(() => void booked++);
      }
    }

    expect(problem).toMatchObject({ status: 409, detail: expect.stringContaining('Start over') });
    expect(booked).toBeGreaterThan(20);
    expect(good(await appointmentsOf(PAT, 0)).appointments).toHaveLength(20);
    const size = [...cookies.values].reduce((sum, [name, value]) => sum + name.length + value.length + 3, 0);
    expect(size, 'the most that Vercel takes in one header').toBeLessThan(16_000);
  });

  it('counts for nothing when it was changed by hand', async () => {
    await redirectOf(book(DOE, await firstFree(), form({})));
    cookies.set('healthpack-preview.0', 'nonsense', {});

    expect(good(await appointmentsOf(PAT, 0)).appointments).toHaveLength(2);
  });
});
