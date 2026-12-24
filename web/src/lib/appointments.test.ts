import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf, patientsNamed } from '../../test/gateway';
import { type Appointment, appointment, appointmentsOf, freeWeek, isOpen, nextAppointment, practitioners, specialtyName } from './appointments';
import { dayOf } from './practice';
import { clinicTimes } from './times';

type Gateway = Awaited<ReturnType<typeof gatewayWith>>;
let gateway: Gateway;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway.server.close());

const HOUR = 3_600_000;
const inHours = (hours: number) => new Date(Date.now() + hours * HOUR).toISOString();

const one = (id: string, start: string, over: Partial<Appointment> = {}): Appointment => ({
  id,
  practitionerId: 'p1',
  patientId: 'x1',
  slotStart: start,
  slotEnd: start,
  status: 'CONFIRMED',
  reason: null,
  cancelReason: null,
  createdAt: start,
  updatedAt: start,
  version: 3,
  ...over,
});

const doctor = (id: string, fullName: string) => ({ body: { id, fullName, specialty: 'CARDIOLOGY' } });

describe("a patient's appointments", () => {
  it('come with names, each looked up once, and survive a name that cannot be found', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/appointments': pageOf(
        [one('a', inHours(1)), one('b', inHours(2)), one('c', inHours(3), { practitionerId: 'gone' })],
        1,
        4,
      ),
      'GET /api/v1/practitioners/p1': doctor('p1', 'Dr Lena Moreau'),
    });

    const answer = await appointmentsOf('x1', 1);

    expect(answer).toMatchObject({ ok: true, data: { page: 1, totalPages: 4 } });
    expect(answer.ok && answer.data.appointments.map((found) => found.practitionerName)).toEqual([
      'Dr Lena Moreau',
      'Dr Lena Moreau',
      null,
    ]);
    expect(gateway.asked()).toHaveLength(3);
    expect(gateway.asked()[0]).toBe('GET /api/v1/appointments?patientId=x1&page=1&size=20');
  });

  it('show one, or why it cannot be shown', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/appointments/a': { body: one('a', inHours(1)) } });

    expect(await appointment('a')).toMatchObject({ ok: true, data: { id: 'a', practitionerName: null } });
    expect(await appointment('b')).toMatchObject({ ok: false, problem: { status: 404 } });
  });

  it('know the next one: the earliest that will still take place', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/appointments': pageOf([
        one('later', inHours(48)),
        one('next', inHours(24), { status: 'REQUESTED' }),
        one('cancelled', inHours(2), { status: 'CANCELLED' }),
        one('past', inHours(-2)),
      ]),
    });

    expect(await nextAppointment('x1')).toMatchObject({ ok: true, data: { id: 'next' } });
  });

  it('may have nothing coming up', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/appointments': pageOf([one('past', inHours(-2))]) });

    expect(await nextAppointment('x1')).toEqual({ ok: true, data: null });
  });

  it('can be changed only while they are still to come', async () => {
    gateway = await gatewayWith({});
    expect(isOpen(one('a', inHours(1)))).toBe(true);
    expect(isOpen(one('a', inHours(-1)))).toBe(false);
    expect(isOpen(one('a', inHours(1), { status: 'CANCELLED' }))).toBe(false);
    expect(isOpen(one('a', inHours(1), { status: 'COMPLETED' }))).toBe(false);
  });
});

describe('a week of free times', () => {
  const paris = clinicTimes('Europe/Paris');
  const slot = (start: string) => ({ start, end: start });

  it("has seven days, sorted by the clinic's calendar", async () => {
    gateway = await gatewayWith({
      'GET /api/v1/practitioners/p1/slots': {
        body: { timeZone: 'Europe/Paris', slots: [slot('2026-12-24T08:00:00Z'), slot('2026-12-24T23:30:00Z')] },
      },
    });

    const week = await freeWeek('p1', '2026-12-24', paris);

    expect(week.ok && week.data.days.map(({ day, slots }) => `${day} ${slots.length}`)).toEqual([
      '2026-12-24 1',
      '2026-12-25 1',
      '2026-12-26 0',
      '2026-12-27 0',
      '2026-12-28 0',
      '2026-12-29 0',
      '2026-12-30 0',
    ]);
    expect(gateway.asked()).toEqual(['GET /api/v1/practitioners/p1/slots?from=2026-12-24&days=7']);
  });

  it('points to the next free day when it is empty', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/practitioners/p1/slots': (_, query) => ({
        body: { timeZone: 'Europe/Paris', slots: query.get('days') === '31' ? [slot('2027-01-04T08:00:00Z')] : [] },
      }),
    });

    expect(await freeWeek('p1', '2026-12-24', paris)).toMatchObject({ ok: true, data: { nextFree: '2027-01-04' } });
    expect(gateway.asked()[1]).toBe('GET /api/v1/practitioners/p1/slots?from=2026-12-31&days=31');
  });

  it('has no next free day when nothing is offered at all', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/practitioners/p1/slots': { body: { timeZone: 'Europe/Paris', slots: [] } },
    });

    expect(await freeWeek('p1', '2026-12-24', paris)).toMatchObject({ ok: true, data: { nextFree: null } });
  });
});

describe('practitioners', () => {
  it('are listed by name, with their specialty in plain words', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/practitioners': pageOf([doctor('p1', 'Dr Lena Moreau').body]) });

    expect(await practitioners()).toMatchObject({ ok: true, data: [{ fullName: 'Dr Lena Moreau' }] });
    expect(gateway.asked()[0]).toBe('GET /api/v1/practitioners?size=100&sort=fullName&sort=id');
    expect(specialtyName('GENERAL_PRACTICE')).toBe('General practice');
  });

  it('see their day with the names of the patients', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/practitioners/p1/appointments': pageOf([
        one('a', inHours(1)),
        one('b', inHours(2)),
        one('c', inHours(3), { patientId: 'gone' }),
      ]),
      'POST /graphql': patientsNamed({ x1: 'Iris Novak' }),
    });

    const day = await dayOf('p1', '2026-12-24');

    expect(day.ok && day.data.map((visit) => visit.patientName)).toEqual(['Iris Novak', 'Iris Novak', null]);
    // One question for all of them
    expect(gateway.asked()).toEqual([expect.stringContaining('/practitioners/p1/appointments'), 'POST /graphql']);
  });

  it('ask for fifty names at a time, and go on without them when nobody answers', async () => {
    const many = Array.from({ length: 51 }, (_, at) => one(`a${at}`, inHours(1), { patientId: `x${at}` }));
    const day = { 'GET /api/v1/practitioners/p1/appointments': pageOf(many) };
    gateway = await gatewayWith({ ...day, 'POST /graphql': patientsNamed({ x0: 'Iris Novak', x50: 'Pat Jones' }) });
    const named = await dayOf('p1', '2026-12-24');
    expect(named.ok && [named.data[0]?.patientName, named.data[50]?.patientName]).toEqual(['Iris Novak', 'Pat Jones']);
    expect(gateway.asked().filter((line) => line === 'POST /graphql')).toHaveLength(2);
    await gateway.server.close();

    gateway = await gatewayWith({ ...day, 'POST /graphql': { status: 503 } });
    const nameless = await dayOf('p1', '2026-12-24');
    expect(nameless.ok && nameless.data.every((visit) => visit.patientName === null)).toBe(true);
  });
});
