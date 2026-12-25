import type { paths } from '@/api/scheduling';
import { plusDays } from '@/lib/times';
import { asked, found, only, own, pageOf, reasonIn, Refusal, service } from './routes';
import { clockIn, later, moment } from './seed';
import { type Appointment, newId, type World } from './world';

const HOLD = 5 * 60_000;
const MINUTE = 60_000;
const WEEKDAYS = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];

const { routes, on, onForgotten } = service<paths>();
export { routes as scheduling };

on('get', '/api/v1/practitioners', (call) => {
  const specialty = call.query.get('specialty');
  return pageOf(call, call.world.practitioners.filter((one) => !specialty || one.specialty === specialty), 'fullName');
});
on('get', '/api/v1/practitioners/{id}', ({ world, part }) => found(world.practitioners, part('id'), 'practitioner'));

on('post', '/api/v1/practitioners', (call, { npi, fullName, specialty }) => {
  only(call, 'ADMIN');
  const { world, now } = call;
  if (world.practitioners.some((one) => one.npi === npi)) {
    throw new Refusal(409, 'A practitioner with this NPI is already registered');
  }
  if (!/^\d{10}$/.test(npi)) {
    throw new Refusal(400, 'npi: must have ten digits');
  }
  const practitioner = { id: newId(world), npi, fullName, specialty, createdAt: now, updatedAt: now, version: 0 };
  world.practitioners.push(practitioner);
  return practitioner;
});

on('get', '/api/v1/practitioners/{id}/contact', (call) => {
  only(call, 'ADMIN', 'PRACTITIONER');
  return call.world.contacts[call.part('id')] ?? { email: null, phone: null };
});
on('put', '/api/v1/practitioners/{id}/contact', (call, { email, phone = null }) => {
  only(call, 'ADMIN', 'PRACTITIONER');
  const { id } = found(call.world.practitioners, call.part('id'), 'practitioner');
  return (call.world.contacts[id] = { email, phone });
});

on('get', '/api/v1/practitioners/{practitionerId}/availability', ({ world, part }) => world.hours[part('practitionerId')] ?? []);
on('put', '/api/v1/practitioners/{practitionerId}/availability', (call, { hours }) => {
  only(call, 'ADMIN', 'PRACTITIONER');
  const { id } = found(call.world.practitioners, call.part('practitionerId'), 'practitioner');
  const overlap = hours.some((one, index) =>
    hours.slice(index + 1).some((other) => one.day === other.day && one.from < other.to && other.from < one.to),
  );
  if (overlap) {
    throw new Refusal(400, 'Two of these working hours overlap on the same day');
  }
  return (call.world.hours[id] = hours);
});

on('get', '/api/v1/practitioners/{practitionerId}/slots', (call) => {
  const { world, part } = call;
  const { id } = found(world.practitioners, part('practitionerId'), 'practitioner');
  const days = Math.min(Number(call.query.get('days') ?? 7), 31);
  const from = asked(call, 'from');
  const slots = Array.from({ length: days }, (_, index) => offered(world, id, plusDays(from, index))).flat();
  return { timeZone: world.zone, slots: slots.filter((slot) => slot.start > call.now && !isTaken(world, id, slot)) };
});

on('get', '/api/v1/practitioners/{practitionerId}/appointments', (call) => {
  only(call, 'ADMIN', 'PRACTITIONER');
  const { isoDay } = clockIn(call.world.zone);
  const date = asked(call, 'date');
  const theirs = call.world.appointments.filter(
    (one) => one.practitionerId === call.part('practitionerId') && isoDay(one.slotStart) === date,
  );
  return pageOf(call, theirs, 'slotStart', 'id');
});

on('get', '/api/v1/appointments', (call) => {
  const patientId = asked(call, 'patientId');
  own(call, patientId);
  return pageOf(call, call.world.appointments.filter((one) => one.patientId === patientId), 'slotStart,desc', 'id,desc');
});
on('get', '/api/v1/appointments/{id}', (call) => {
  const appointment = found(call.world.appointments, call.part('id'), 'appointment');
  own(call, appointment.patientId);
  return appointment;
});

// One browser is alone in its world, so nobody else can take the time meanwhile. Only the check is real
onForgotten('post', '/api/v1/slots/hold', ({ world, now }, { practitionerId, slotStart, slotEnd }) => {
  requireFree(world, practitionerId, slotStart, slotEnd, now);
  return { practitionerId, slotStart, slotEnd, expiresAt: later(now, HOLD) };
});
onForgotten('post', '/api/v1/slots/release', () => undefined);

on('post', '/api/v1/appointments', (call, { practitionerId, patientId, slotStart, slotEnd, reason = null }) => {
  own(call, patientId);
  const { world, now } = call;
  requireActive(world, patientId);
  requireFree(world, practitionerId, slotStart, slotEnd, now);
  const appointment: Appointment = {
    id: newId(world),
    practitionerId,
    patientId,
    slotStart,
    slotEnd,
    status: 'REQUESTED',
    reason,
    cancelReason: null,
    createdAt: now,
    updatedAt: now,
    version: 0,
  };
  world.appointments.push(appointment);
  return appointment;
});

on('put', '/api/v1/appointments/{id}/reschedule', (call, { slotStart, slotEnd }) => {
  const { world, now, seen } = call;
  const appointment = found(world.appointments, call.part('id'), 'appointment');
  own(call, appointment.patientId);
  if (appointment.version !== seen) {
    throw new Refusal(409, 'This appointment was changed by someone else — reload and try again');
  }
  if (appointment.status === 'CANCELLED' || appointment.status === 'COMPLETED') {
    throw new Refusal(409, `a ${appointment.status} appointment cannot be rescheduled`);
  }
  requireFree(world, appointment.practitionerId, slotStart, slotEnd, now, appointment.id);
  return changed(appointment, now, { slotStart, slotEnd });
});

on('post', '/api/v1/appointments/{id}/cancel', (call, body) => {
  const appointment = found(call.world.appointments, call.part('id'), 'appointment');
  own(call, appointment.patientId);
  if (appointment.status === 'CANCELLED' || appointment.status === 'COMPLETED') {
    throw new Refusal(409, `a ${appointment.status} appointment cannot be cancelled`);
  }
  return changed(appointment, call.now, { status: 'CANCELLED', cancelReason: reasonIn(body) });
});

on('post', '/api/v1/appointments/{id}/confirm', (call) => {
  only(call, 'ADMIN', 'PRACTITIONER');
  const appointment = found(call.world.appointments, call.part('id'), 'appointment');
  if (appointment.status !== 'REQUESTED') {
    throw new Refusal(409, `only a requested appointment can be confirmed, was ${appointment.status}`);
  }
  return changed(appointment, call.now, { status: 'CONFIRMED' });
});

on('post', '/api/v1/appointments/{id}/complete', (call) => {
  only(call, 'ADMIN', 'PRACTITIONER');
  const appointment = found(call.world.appointments, call.part('id'), 'appointment');
  if (appointment.status !== 'CONFIRMED') {
    throw new Refusal(409, `only a confirmed appointment can be completed, was ${appointment.status}`);
  }
  return changed(appointment, call.now, { status: 'COMPLETED' });
});

/** What a service does with every change: a new version, and when it was. */
export function changed<T extends { version: number }>(one: T, now: string, change: Partial<T>): T {
  return Object.assign(one, change, { version: one.version + 1 }, 'updatedAt' in one && { updatedAt: now });
}

export function requireActive(world: World, patientId: string): void {
  if (found(world.patients, patientId, 'patient').status !== 'ACTIVE') {
    throw new Refusal(409, `Patient ${patientId} is no longer active`);
  }
}

interface Slot {
  start: string;
  end: string;
}

/** Every time that the working hours of a day give, taken or not. */
function offered(world: World, practitionerId: string, day: string): Slot[] {
  const times = clockIn(world.zone);
  const weekday = WEEKDAYS[new Date(`${day}T00:00:00Z`).getUTCDay()];
  return (world.hours[practitionerId] ?? [])
    .filter((hours) => hours.day === weekday)
    .toSorted((a, b) => a.from.localeCompare(b.from))
    .flatMap(({ from, to, slotMinutes = 30 }) => {
      const length = slotMinutes * MINUTE;
      const opens = moment(times, day, from);
      const count = Math.floor((Date.parse(moment(times, day, to)) - Date.parse(opens)) / length);
      return Array.from({ length: Math.max(count, 0) }, (_, index) => ({
        start: later(opens, index * length),
        end: later(opens, (index + 1) * length),
      }));
    });
}

function isTaken(world: World, practitionerId: string, { start, end }: Slot, except?: string): boolean {
  return world.appointments.some(
    (one) =>
      one.practitionerId === practitionerId &&
      one.status !== 'CANCELLED' &&
      one.id !== except &&
      one.slotStart < end &&
      start < one.slotEnd,
  );
}

function requireFree(world: World, practitionerId: string, start: string, end: string, now: string, except?: string): void {
  const { isoDay } = clockIn(world.zone);
  found(world.practitioners, practitionerId, 'practitioner');
  const known = !Number.isNaN(Date.parse(start)) && offered(world, practitionerId, isoDay(start)).some((slot) => slot.start === start && slot.end === end);
  if (!known || start <= now) {
    throw new Refusal(409, "This is not one of the practitioner's bookable slots");
  }
  if (isTaken(world, practitionerId, { start, end }, except)) {
    throw new Refusal(409, 'This slot is no longer available');
  }
}
