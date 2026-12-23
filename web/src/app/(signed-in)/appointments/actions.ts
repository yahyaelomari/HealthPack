'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import type { Problem } from '@/lib/answer';
import type { Slot } from '@/lib/appointments';
import { answerTo, scheduling } from '@/lib/gateway';

export async function cancel(id: string, _before: Problem | null, form: FormData): Promise<Problem> {
  const answer = await answerTo(
    scheduling().POST('/api/v1/appointments/{id}/cancel', {
      params: { path: { id } },
      body: { reason: String(form.get('reason') ?? '').trim() },
    }),
  );
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/', 'layout');
  redirect(`/appointments/${id}?cancelled`);
}

/** `version` is the one the page showed. If the appointment changed since, the service refuses. */
export async function move(id: string, version: number, _practitionerId: string, slot: Slot): Promise<Problem> {
  const answer = await answerTo(
    scheduling().PUT('/api/v1/appointments/{id}/reschedule', {
      params: { path: { id }, header: { 'If-Match': version } },
      body: { slotStart: slot.start, slotEnd: slot.end },
    }),
  );
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/', 'layout');
  redirect(`/appointments/${id}?moved`);
}
