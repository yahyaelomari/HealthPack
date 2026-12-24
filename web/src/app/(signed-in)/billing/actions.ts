'use server';

import { revalidatePath } from 'next/cache';
import type { Answer, Problem } from '@/lib/answer';
import { answerTo, billing } from '@/lib/gateway';
import { centsOf } from '@/lib/money';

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

export async function submitClaim(id: string, _before: Problem | null, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      billing().POST('/api/v1/invoices/{id}/claims', {
        params: { path: { id } },
        body: {
          insurer: String(form.get('insurer') ?? '').trim(),
          memberNumber: String(form.get('memberNumber') ?? '').trim(),
        },
      }),
    ),
  );
}

/** What the insurer wrote back. An amount belongs to a yes, and only to that. */
export async function answerClaim(claimId: string, _before: Problem | null, form: FormData): Promise<Problem | null> {
  const accepted = form.get('decision') === 'ACCEPTED';
  return shownAgain(
    await answerTo(
      billing().POST('/api/v1/claims/{id}/answer', {
        params: { path: { id: claimId } },
        body: {
          decision: accepted ? 'ACCEPTED' : 'DENIED',
          coveredCents: accepted ? centsOf(String(form.get('covered') ?? '')) : null,
          reason: String(form.get('reason') ?? '').trim() || null,
        },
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
