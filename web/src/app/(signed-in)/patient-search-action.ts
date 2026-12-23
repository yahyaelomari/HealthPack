'use server';

import type { Answer } from '@/lib/answer';
import { answerTo, patients } from '@/lib/gateway';
import type { PatientSummary } from '@/lib/practice';

export interface Found {
  patients: PatientSummary[];
  total: number;
}

export async function searchPatients(_before: Answer<Found> | null, form: FormData): Promise<Answer<Found>> {
  const lastName = String(form.get('lastName') ?? '').trim();
  const answer = await answerTo(
    patients().GET('/api/v1/patients', {
      params: { query: { lastName, size: 20, sort: ['lastName', 'firstName', 'id'] } },
    }),
  );
  if (!answer.ok) {
    return answer;
  }
  return { ok: true, data: { patients: answer.data.content, total: answer.data.page.totalElements } };
}
