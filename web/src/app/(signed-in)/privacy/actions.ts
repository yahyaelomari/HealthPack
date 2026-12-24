'use server';

import { revalidatePath } from 'next/cache';
import type { Problem } from '@/lib/answer';
import { answerTo, identity } from '@/lib/gateway';

/** Safe to repeat: allowing something twice, or taking it back twice, changes nothing. */
export async function decideAboutAssistant(_before: Problem | null, form: FormData): Promise<Problem | null> {
  const params = { path: { scope: 'AI_ASSISTANT' as const } };
  // No patient here: the service takes the one this login stands for, so nobody can decide for someone else.
  const answer =
    form.get('decision') === 'allow'
      ? await answerTo(identity().PUT('/api/v1/consents/{scope}', { params }))
      : await answerTo(identity().DELETE('/api/v1/consents/{scope}', { params }));
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/privacy');
  return null;
}
