'use server';

import type { Problem } from '@/lib/answer';
import { answerTo, identity } from '@/lib/gateway';

export type Linked = { linked: true } | { linked: false; problem: Problem };

/** Says whose record a login opens. The service refuses a login or a record that is linked already. */
export async function linkLogin(
  type: 'PATIENT' | 'PRACTITIONER',
  targetId: string,
  _before: Linked | null,
  form: FormData,
): Promise<Linked> {
  const subject = String(form.get('subject') ?? '').trim();
  const answer = await answerTo(identity().POST('/api/v1/identity/links', { body: { subject, type, targetId } }));
  return answer.ok ? { linked: true } : { linked: false, problem: answer.problem };
}
