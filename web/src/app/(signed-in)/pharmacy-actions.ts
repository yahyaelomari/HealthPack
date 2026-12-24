'use server';

import type { components } from '@/api/pharmacy';
import type { Answer, Problem } from '@/lib/answer';
import { answerTo, pharmacy } from '@/lib/gateway';

export type OpenPrescription = components['schemas']['PrescriptionResponse'];

/** What can be handed out to a patient now, the oldest first. */
export async function openPrescriptions(patientId: string): Promise<Answer<OpenPrescription[]>> {
  const answer = await answerTo(
    pharmacy().GET('/api/v1/prescriptions', {
      params: { query: { patientId, status: ['ACTIVE'], size: 100, sort: ['issuedAt', 'id'] } },
    }),
  );
  return answer.ok ? { ok: true, data: answer.data.content } : answer;
}

/**
 * `version` is the one the pharmacist saw. If someone else handed it out meanwhile, the service refuses.
 * `key` stays the same when a click is repeated, so that a lost answer can't hand it out twice.
 */
export async function handOut(id: string, version: number, key: string): Promise<Problem | null> {
  const answer = await answerTo(
    pharmacy().POST('/api/v1/prescriptions/{id}/dispense', {
      params: { path: { id }, header: { 'Idempotency-Key': key } },
      body: { version },
    }),
  );
  return answer.ok ? null : answer.problem;
}
