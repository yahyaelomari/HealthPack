'use server';

import type { Answer } from '@/lib/answer';
import { clock } from '@/lib/clock';
import { answerTo, patients } from '@/lib/gateway';
import type { PatientSummary } from '@/lib/practice';

export interface Found {
  patients: PatientSummary[];
  total: number;
  /** At the clinic, which may be ahead of the browser. An age is counted until then. */
  today: string;
}

/** With the name that was asked for: React empties a form after it was sent, and this one shows the name again. */
export type Search = Answer<Found> & { asked: string };

export async function searchPatients(_before: Search | null, form: FormData): Promise<Search> {
  const lastName = String(form.get('lastName') ?? '').trim();
  const answer = await answerTo(
    patients().GET('/api/v1/patients', {
      params: { query: { lastName, size: 20, sort: ['lastName', 'firstName', 'id'] } },
    }),
  );
  if (!answer.ok) {
    return { ...answer, asked: lastName };
  }
  const { content, page } = answer.data;
  const today = (await clock()).isoDay(new Date());
  return { ok: true, data: { patients: content, total: page.totalElements, today }, asked: lastName };
}
