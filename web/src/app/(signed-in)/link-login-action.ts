'use server';

import { revalidatePath } from 'next/cache';
import type { Problem } from '@/lib/answer';
import { answerTo, identity } from '@/lib/gateway';

export type Linked = { linked: true } | { linked: false; problem: Problem };
export type LinkType = 'PATIENT' | 'PRACTITIONER';

/** Says whose record a login opens. The service refuses a login or a record that is linked already. */
export async function linkLogin(
  type: LinkType,
  targetId: string,
  _before: Linked | null,
  form: FormData,
): Promise<Linked> {
  const subject = String(form.get('subject') ?? '').trim();
  const answer = await answerTo(identity().POST('/api/v1/identity/links', { body: { subject, type, targetId } }));
  if (!answer.ok) {
    return { linked: false, problem: answer.problem };
  }
  shownAgain(type, targetId);
  return { linked: true };
}

/** Ends what a login opens. When a colleague was faster it is gone already, which is what was wanted. */
export async function takeLoginAway(linkId: string, type: LinkType, targetId: string): Promise<Problem | null> {
  const answer = await answerTo(identity().DELETE('/api/v1/identity/links/{id}', { params: { path: { id: linkId } } }));
  if (!answer.ok && answer.problem.status !== 404) {
    return answer.problem;
  }
  shownAgain(type, targetId);
  return null;
}

function shownAgain(type: LinkType, targetId: string): void {
  revalidatePath(`/${type === 'PATIENT' ? 'patients' : 'practitioners'}/${targetId}`);
}
