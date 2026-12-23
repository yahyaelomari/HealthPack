'use server';

import { revalidatePath } from 'next/cache';
import type { Answer, Problem } from '@/lib/answer';
import { answerTo, billing } from '@/lib/gateway';

export async function addLine(id: string, _before: Problem | null, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      billing().POST('/api/v1/invoices/{id}/lines', {
        params: { path: { id } },
        body: { code: String(form.get('code') ?? ''), quantity: Number(form.get('quantity')) },
      }),
    ),
  );
}

export async function removeLine(id: string, lineId: string): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      billing().DELETE('/api/v1/invoices/{id}/lines/{lineId}', { params: { path: { id, lineId } } }),
    ),
  );
}

export async function issue(id: string): Promise<Problem | null> {
  return shownAgain(await answerTo(billing().POST('/api/v1/invoices/{id}/issue', { params: { path: { id } } })));
}

export async function markVoid(id: string, _before: Problem | null, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      billing().POST('/api/v1/invoices/{id}/void', {
        params: { path: { id } },
        body: { reason: String(form.get('reason') ?? '').trim() },
      }),
    ),
  );
}

/** The page loads the invoice again, so it shows what the service saved. */
function shownAgain(answer: Answer<unknown>): Problem | null {
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/billing', 'layout');
  return null;
}
