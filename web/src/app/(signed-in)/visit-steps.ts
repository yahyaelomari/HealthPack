'use server';

import { revalidatePath } from 'next/cache';
import type { Problem } from '@/lib/answer';
import { answerTo, scheduling } from '@/lib/gateway';

export type Step = 'confirm' | 'complete';

export async function takeStep(id: string, step: Step): Promise<Problem | null> {
  const params = { path: { id } };
  const answer = await answerTo(
    step === 'confirm'
      ? scheduling().POST('/api/v1/appointments/{id}/confirm', { params })
      : scheduling().POST('/api/v1/appointments/{id}/complete', { params }),
  );
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/today');
  return null;
}
