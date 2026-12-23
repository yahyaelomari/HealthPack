import 'server-only';
import type { components } from '@/api/patient';
import type { Answer } from './answer';
import type { Appointment } from './appointments';
import { answerTo, patients, scheduling } from './gateway';

export type PatientSummary = components['schemas']['PatientSummaryResponse'];

export interface Visit extends Appointment {
  patientName: string | null;
}

/** A practitioner's day, earliest first, with the names of the patients. */
export async function dayOf(practitionerId: string, date: string): Promise<Answer<Visit[]>> {
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners/{practitionerId}/appointments', {
      params: { path: { practitionerId }, query: { date } },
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

/** One call per patient, until bff-graphql asks for all of them at once. Null when a name can't be looked up. */
export async function patientNames(ids: string[]): Promise<Map<string, string | null>> {
  return new Map(await Promise.all([...new Set(ids)].map(async (id) => [id, await nameOf(id)] as const)));
}

async function nameOf(id: string): Promise<string | null> {
  const answer = await answerTo(patients().GET('/api/v1/patients/{id}', { params: { path: { id } } }));
  return answer.ok ? answer.data.fullName : null;
}
