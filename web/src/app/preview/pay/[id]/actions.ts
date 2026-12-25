'use server';

import { redirect } from 'next/navigation';
import type { Problem } from '@/lib/answer';
import { answerTo, asCaller } from '@/lib/gateway';
import { settings } from '@/lib/settings';

/** What Stripe would tell billing-service. The real system has no such address, so there this ends in a refusal. */
export async function pretendToPay(payment: string, invoice: string): Promise<Problem | null> {
  const { gatewayUrl } = settings();
  const response = await asCaller(
    new Request(`${gatewayUrl}/preview/payments/${encodeURIComponent(payment)}/pay`, { method: 'POST' }),
  );
  const body: unknown = await response.json().catch(() => null);
  const answer = await answerTo(Promise.resolve(response.ok ? { data: body, response } : { error: body, response }));
  if (!answer.ok) {
    return answer.problem;
  }
  redirect(`/invoices/${encodeURIComponent(invoice)}?paid`);
}
