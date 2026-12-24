import 'server-only';
import type { components } from '@/api/patient';
import type { Answer } from './answer';
import type { Appointment } from './appointments';
import { ask, graphql } from './bff';
import { answerTo, scheduling } from './gateway';

export type PatientSummary = components['schemas']['PatientSummaryResponse'];

export interface Visit extends Appointment {
  patientName: string | null;
}

/** Every five minutes for eight hours. */
const MOST_IN_A_DAY = 100;

/** A practitioner's day, earliest first, with the names of the patients. */
export async function dayOf(practitionerId: string, date: string): Promise<Answer<Visit[]>> {
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners/{practitionerId}/appointments', {
      params: { path: { practitionerId }, query: { date, size: MOST_IN_A_DAY } },
    }),
  );
  if (!answer.ok) {
    return answer;
  }
  const names = await patientNames(answer.data.content.map((one) => one.patientId));
  return {
    ok: true,
    data: answer.data.content.map((one) => ({ ...one, patientName: names.get(one.patientId) ?? null })),
  };
}

const NAMES = graphql(`
  query Names($ids: [ID!]!) {
    patients(ids: $ids) {
      id
      firstName
      lastName
    }
  }
`);

/** The most that bff-graphql takes in one question. */
const MOST_AT_ONCE = 50;

/** One call for up to fifty patients. A name that can't be looked up is missing. */
export async function patientNames(ids: string[]): Promise<Map<string, string>> {
  const wanted = [...new Set(ids)];
  const calls = Array.from({ length: Math.ceil(wanted.length / MOST_AT_ONCE) }, (_, call) =>
    ask(NAMES, { ids: wanted.slice(call * MOST_AT_ONCE, (call + 1) * MOST_AT_ONCE) }),
  );
  const found = (await Promise.all(calls)).flatMap((answer) => (answer.ok ? (answer.data.data.patients ?? []) : []));
  return new Map(found.flatMap((one) => (one ? [[one.id, `${one.firstName} ${one.lastName}`] as const] : [])));
}
