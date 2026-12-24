import 'server-only';
import type { components } from '@/api/billing';
import type { Answer } from './answer';
import { answerTo, billing } from './gateway';

type Schemas = components['schemas'];
export type Payment = Schemas['PaymentResponse'];
export type Claim = Schemas['ClaimResponse'];

// An invoice with more attempts than this isn't one that somebody reads to the end
const PAGE_SIZE = 20;

/** Every attempt to pay an invoice, newest first. */
export async function paymentsOf(invoiceId: string): Promise<Answer<Payment[]>> {
  return contentOf(
    await answerTo(
      billing().GET('/api/v1/invoices/{id}/payments', {
        params: { path: { id: invoiceId }, query: { size: PAGE_SIZE } },
      }),
    ),
  );
}

/** What insurers were asked to pay of an invoice, newest first. */
export async function claimsOf(invoiceId: string): Promise<Answer<Claim[]>> {
  return contentOf(
    await answerTo(
      billing().GET('/api/v1/invoices/{id}/claims', {
        params: { path: { id: invoiceId }, query: { size: PAGE_SIZE } },
      }),
    ),
  );
}

/** For an administrator: the payments that didn't come to an end by themselves. */
export async function stuckPayments(): Promise<Answer<Payment[]>> {
  return contentOf(
    await answerTo(billing().GET('/api/v1/payments', { params: { query: { status: ['FAILED'], size: PAGE_SIZE } } })),
  );
}

function contentOf<T>(answer: Answer<{ content: T[] }>): Answer<T[]> {
  return answer.ok ? { ok: true, data: answer.data.content } : answer;
}

/** The page of Stripe may still be open, or the money may be on its way. */
export function isOpen({ status }: Pick<Payment, 'status'>): boolean {
  return status === 'STARTED' || status === 'WAITING';
}
