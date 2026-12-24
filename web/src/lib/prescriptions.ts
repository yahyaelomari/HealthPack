import 'server-only';
import type { components } from '@/api/pharmacy';
import type { Answer } from './answer';
import { practitionerNames } from './appointments';
import { answerTo, pharmacy } from './gateway';

export interface Prescription extends Pick<
  components['schemas']['PrescriptionResponse'],
  'id' | 'display' | 'dosage' | 'daysSupply' | 'refillsLeft' | 'timesDispensed' | 'status' | 'issuedAt' | 'cancelReason'
> {
  /** Null when the name can't be looked up. The prescription itself still counts. */
  practitionerName: string | null;
}

export interface PrescriptionPage {
  prescriptions: Prescription[];
  page: number;
  totalPages: number;
}

const PAGE_SIZE = 20;

/** A patient's prescriptions, newest first, with the names of those who wrote them. */
export async function prescriptionsOf(patientId: string, page: number): Promise<Answer<PrescriptionPage>> {
  const answer = await answerTo(
    pharmacy().GET('/api/v1/prescriptions', { params: { query: { patientId, page, size: PAGE_SIZE } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page: found } = answer.data;
  const names = await practitionerNames(content.map((one) => one.practitionerId));
  return {
    ok: true,
    data: {
      prescriptions: content.map((one) => ({ ...one, practitionerName: names.get(one.practitionerId) ?? null })),
      page: found.number,
      totalPages: found.totalPages,
    },
  };
}

/** What the patient can do with it now. */
export function stateInWords({
  status,
  timesDispensed,
  refillsLeft,
}: Pick<Prescription, 'status' | 'timesDispensed' | 'refillsLeft'>): string {
  if (status === 'CANCELLED') {
    return 'Cancelled';
  }
  if (status === 'COMPLETED') {
    return 'Handed out, no refills left';
  }
  if (timesDispensed === 0) {
    return 'Ready to pick up at the pharmacy';
  }
  return refillsLeft === 1 ? '1 refill left' : `${refillsLeft} refills left`;
}
