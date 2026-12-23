import 'server-only';
import type { components } from '@/api/scheduling';
import type { Answer } from './answer';
import { answerTo, scheduling } from './gateway';
import { type ClinicTimes, plusDays } from './times';

export type Appointment = components['schemas']['AppointmentResponse'];
export type Practitioner = components['schemas']['PractitionerResponse'];
export type Slot = components['schemas']['Slot'];

export interface Listed extends Appointment {
  /** Null when the name can't be looked up. The appointment itself still counts. */
  practitionerName: string | null;
}

export interface AppointmentPage {
  appointments: Listed[];
  page: number;
  totalPages: number;
}

const PAGE_SIZE = 20;

/** A patient's appointments, latest first, with the names of those who see them. */
export async function appointmentsOf(patientId: string, page: number): Promise<Answer<AppointmentPage>> {
  const answer = await answerTo(
    scheduling().GET('/api/v1/appointments', { params: { query: { patientId, page, size: PAGE_SIZE } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page: found } = answer.data;
  return {
    ok: true,
    data: { appointments: await withNames(content), page: found.number, totalPages: found.totalPages },
  };
}

export async function appointment(id: string): Promise<Answer<Listed>> {
  const answer = await answerTo(scheduling().GET('/api/v1/appointments/{id}', { params: { path: { id } } }));
  if (!answer.ok) {
    return answer;
  }
  const [listed] = await withNames([answer.data]);
  return { ok: true, data: listed ?? { ...answer.data, practitionerName: null } };
}

export function practitioner(id: string): Promise<Answer<Practitioner>> {
  return answerTo(scheduling().GET('/api/v1/practitioners/{id}', { params: { path: { id } } }));
}

async function withNames(appointments: Appointment[]): Promise<Listed[]> {
  const names = await practitionerNames(appointments.map((one) => one.practitionerId));
  return appointments.map((one) => ({ ...one, practitionerName: names.get(one.practitionerId) ?? null }));
}

/** Each practitioner once, however often their ID is there. One whose name can't be looked up is left out. */
export async function practitionerNames(ids: string[]): Promise<Map<string, string>> {
  const answers = await Promise.all([...new Set(ids)].map(practitioner));
  return new Map(answers.flatMap((answer) => (answer.ok ? [[answer.data.id, answer.data.fullName]] : [])));
}

/** Moving and cancelling are for appointments still to come. The service has the last word. */
export function isOpen({ status, slotStart }: Appointment, now = Date.now()): boolean {
  return (status === 'REQUESTED' || status === 'CONFIRMED') && Date.parse(slotStart) > now;
}

export interface Week {
  /** Seven days from the one asked for, those without a free time included. */
  days: { day: string; slots: Slot[] }[];
  /** The first day after this week with a free time, looked up only when the week has none. */
  nextFree: string | null;
}

const DAYS_SHOWN = 7;
/** The most the service searches at once. */
const DAYS_AHEAD = 31;

export async function freeWeek(practitionerId: string, from: string, times: ClinicTimes): Promise<Answer<Week>> {
  const answer = await freeSlots(practitionerId, from, DAYS_SHOWN);
  if (!answer.ok) {
    return answer;
  }
  const byDay = Map.groupBy(answer.data, (slot) => times.isoDay(slot.start));
  const days = Array.from({ length: DAYS_SHOWN }, (_, index) => {
    const day = plusDays(from, index);
    return { day, slots: byDay.get(day) ?? [] };
  });
  return { ok: true, data: { days, nextFree: byDay.size > 0 ? null : await nextFree(practitionerId, from, times) } };
}

async function nextFree(practitionerId: string, from: string, times: ClinicTimes): Promise<string | null> {
  const later = await freeSlots(practitionerId, plusDays(from, DAYS_SHOWN), DAYS_AHEAD);
  const first = later.ok ? later.data[0] : undefined;
  return first ? times.isoDay(first.start) : null;
}

async function freeSlots(practitionerId: string, from: string, days: number): Promise<Answer<Slot[]>> {
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners/{practitionerId}/slots', {
      params: { path: { practitionerId }, query: { from, days } },
    }),
  );
  return answer.ok ? { ok: true, data: answer.data.slots } : answer;
}

/** Everyone who can be booked. One page holds a clinic's whole staff. */
export async function practitioners(): Promise<Answer<Practitioner[]>> {
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners', { params: { query: { size: 100, sort: ['fullName', 'id'] } } }),
  );
  return answer.ok ? { ok: true, data: answer.data.content } : answer;
}

/** "GENERAL_PRACTICE" as people write it: "General practice" */
export function specialtyName(specialty: Practitioner['specialty']): string {
  const words = specialty.toLowerCase().replaceAll('_', ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The first one still to come. A hundred are more than anyone has ahead of them. */
export async function nextAppointment(patientId: string): Promise<Answer<Listed | null>> {
  const answer = await answerTo(
    scheduling().GET('/api/v1/appointments', { params: { query: { patientId, size: 100 } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const open = answer.data.content.filter((one) => isOpen(one));
  const first = open.toSorted((a, b) => Date.parse(a.slotStart) - Date.parse(b.slotStart)).slice(0, 1);
  const [named] = await withNames(first);
  return { ok: true, data: named ?? null };
}
