import 'server-only';
import type { components as Clinical } from '@/api/clinical';
import type { components as Lab } from '@/api/lab';
import type { components as Pharmacy } from '@/api/pharmacy';
import type { Answer } from './answer';
import { answerTo, clinical, lab, pharmacy } from './gateway';
import { patientNames } from './practice';

export type Encounter = Clinical['schemas']['EncounterResponse'];
export type Observation = Clinical['schemas']['ObservationResponse'];
export type Condition = Clinical['schemas']['ConditionResponse'];
export type LabOrder = Lab['schemas']['LabOrderResponse'];
export type Prescribed = Pharmacy['schemas']['PrescriptionResponse'];
export type VisitType = Encounter['type'];

export interface VisitRecord {
  encounter: Encounter;
  patientName: string | null;
  /** Each part comes from a service of its own, and one that is down doesn't take the others with it. */
  observations: Answer<Observation[]>;
  conditions: Answer<Condition[]>;
  labOrders: Answer<LabOrder[]>;
  prescriptions: Answer<Prescribed[]>;
}

const MOST = 100;

export async function visitRecord(id: string): Promise<Answer<VisitRecord>> {
  const found = await answerTo(clinical().GET('/api/v1/encounters/{id}', { params: { path: { id } } }));
  if (!found.ok) {
    return found;
  }
  const encounter = found.data;
  const { patientId } = encounter;
  const path = { encounterId: id };
  const query = { patientId, size: MOST };
  const [names, observations, conditions, labOrders, prescriptions] = await Promise.all([
    patientNames([patientId]),
    answerTo(clinical().GET('/api/v1/encounters/{encounterId}/observations', { params: { path } })),
    answerTo(clinical().GET('/api/v1/encounters/{encounterId}/conditions', { params: { path } })),
    answerTo(lab().GET('/api/v1/lab-orders', { params: { query } })),
    answerTo(pharmacy().GET('/api/v1/prescriptions', { params: { query } })),
  ]);
  return {
    ok: true,
    data: {
      encounter,
      patientName: names.get(patientId) ?? null,
      observations,
      conditions,
      labOrders: ofVisit(labOrders, id),
      prescriptions: ofVisit(prescriptions, id),
    },
  };
}

/** Both services list by patient. The newest hundred always include those of a visit that is still open. */
function ofVisit<T extends { encounterId: string }>(answer: Answer<{ content: T[] }>, id: string): Answer<T[]> {
  return answer.ok ? { ok: true, data: answer.data.content.filter(({ encounterId }) => encounterId === id) } : answer;
}

/** The visit that was started for an appointment, so that nobody starts a second one. */
export async function visitFor(appointmentId: string, patientId: string): Promise<Answer<Encounter | undefined>> {
  const answer = await answerTo(
    clinical().GET('/api/v1/encounters', { params: { query: { patientId, size: MOST, sort: ['startedAt,desc'] } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const started = answer.data.content.find(
    (one) => one.appointmentId === appointmentId && one.status !== 'CANCELLED',
  );
  return { ok: true, data: started };
}
