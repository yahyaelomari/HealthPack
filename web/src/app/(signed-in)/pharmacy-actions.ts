'use server';

import type { components } from '@/api/pharmacy';
import type { Answer, Problem } from '@/lib/answer';
import { practitionerNames } from '@/lib/appointments';
import { answerTo, pharmacy } from '@/lib/gateway';

/** The name is null when it can't be looked up. The prescription itself still counts. */
export type OpenPrescription = components['schemas']['PrescriptionResponse'] & { practitionerName: string | null };

/** What can be handed out to a patient now, the oldest first, with the names of those who wrote it. */
export async function openPrescriptions(patientId: string): Promise<Answer<OpenPrescription[]>> {
  const answer = await answerTo(
    pharmacy().GET('/api/v1/prescriptions', {
      params: { query: { patientId, status: ['ACTIVE'], size: 100, sort: ['issuedAt', 'id'] } },
    }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content } = answer.data;
  const names = await practitionerNames(content.map((one) => one.practitionerId));
  return { ok: true, data: content.map((one) => ({ ...one, practitionerName: names.get(one.practitionerId) ?? null })) };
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
