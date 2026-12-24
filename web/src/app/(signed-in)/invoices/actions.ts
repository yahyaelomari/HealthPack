'use server';

import { redirect } from 'next/navigation';
import type { Problem } from '@/lib/answer';
import { answerTo, billing } from '@/lib/gateway';

/** Leads to the page of Stripe where the card is entered. Asked twice, billing-service gives the same page again. */
export async function pay(id: string): Promise<Problem | null> {
  const answer = await answerTo(billing().POST('/api/v1/invoices/{id}/payments', { params: { path: { id } } }));
  if (!answer.ok) {
    return answer.problem;
  }
  return redirect(answer.data.url);
}
