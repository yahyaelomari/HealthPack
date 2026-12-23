'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import type { Answer, Problem } from '@/lib/answer';
import type { Slot } from '@/lib/appointments';
import { answerTo, scheduling } from '@/lib/gateway';
import { me } from '@/lib/me';

// Anyone with a login can call these with anything in them. The services check every value,
// and whose appointment it is comes from the login, never from the form.

/** Keeps a slot for the caller while they fill in the form. */
export async function hold(practitionerId: string, slot: Slot): Promise<Answer<{ expiresAt: string }>> {
  const answer = await answerTo(
    scheduling().POST('/api/v1/slots/hold', {
      body: { practitionerId, slotStart: slot.start, slotEnd: slot.end },
    }),
  );
  return answer.ok ? { ok: true, data: { expiresAt: answer.data.expiresAt } } : answer;
}

/** Gives a slot back at once. Without this it would come free by itself a little later. */
export async function release(practitionerId: string, slot: Slot): Promise<void> {
  await answerTo(
    scheduling().POST('/api/v1/slots/release', {
      body: { practitionerId, slotStart: slot.start, slotEnd: slot.end },
    }),
  );
}

export async function book(practitionerId: string, slot: Slot, form: FormData): Promise<Problem> {
  const who = await me();
  if (!who.ok) {
    return who.problem;
  }
  if (!who.data.patientId) {
    return { status: 403, detail: 'This login is not linked to a patient.', correlationId: null };
  }
  const reason = String(form.get('reason') ?? '').trim();
  const answer = await answerTo(
    scheduling().POST('/api/v1/appointments', {
      body: {
        practitionerId,
        patientId: who.data.patientId,
        slotStart: slot.start,
        slotEnd: slot.end,
        ...(reason && { reason }),
      },
    }),
  );
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/', 'layout');
  redirect(`/appointments/${answer.data.id}?new`);
}
