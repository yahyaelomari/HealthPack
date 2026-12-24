'use server';

import { revalidatePath } from 'next/cache';
import type { Problem } from '@/lib/answer';
import { answerTo, audit, patiently } from '@/lib/gateway';

/** Checks the whole log now. The page then shows what the service found. */
export async function checkNow(): Promise<Problem | null> {
  const answer = await answerTo(audit().POST('/api/v1/audit/verification', { fetch: patiently }));
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/audit');
  return null;
}
