import 'server-only';
import type { Answer } from './answer';
import { answerTo, billing } from './gateway';
import type { InvoiceStatus } from './invoices';

/** How many invoices of all patients are in one state. */
export async function invoicesCounted(status: InvoiceStatus): Promise<Answer<number>> {
  const answer = await answerTo(
    billing().GET('/api/v1/invoices', { params: { query: { status: [status], page: 0, size: 1 } } }),
  );
  return answer.ok ? { ok: true, data: answer.data.page.totalElements } : answer;
}
