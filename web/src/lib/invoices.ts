import 'server-only';
import type { components } from '@/api/billing';
import type { Speak } from '@/words/speak';
import type { Answer } from './answer';
import { answerTo, billing } from './gateway';
import { patientNames } from './practice';
import type { ClinicTimes } from './times';

type Schemas = components['schemas'];
export type Invoice = Schemas['InvoiceResponse'];
export type InvoiceLine = Schemas['InvoiceLineResponse'];
export type InvoiceSummary = Schemas['InvoiceSummaryResponse'];
export type InvoiceStatus = Invoice['status'];
export type Price = Schemas['PriceResponse'];

export interface InvoicePage<T = InvoiceSummary> {
  invoices: T[];
  page: number;
  totalPages: number;
}

const PAGE_SIZE = 20;

/** What the clinic charged a patient, newest first. A draft isn't among them. */
export async function invoicesOf(patientId: string, page: number): Promise<Answer<InvoicePage>> {
  return find({ patientId, page });
}

/** For an administrator: everybody's invoices in one state, with the names of the patients. */
export async function invoicesIn(
  status: InvoiceStatus,
  page: number,
): Promise<Answer<InvoicePage<InvoiceSummary & { patientName: string | null }>>> {
  const answer = await find({ status: [status], page });
  if (!answer.ok) {
    return answer;
  }
  const names = await patientNames(answer.data.invoices.map((one) => one.patientId));
  const invoices = answer.data.invoices.map((one) => ({ ...one, patientName: names.get(one.patientId) ?? null }));
  return { ok: true, data: { ...answer.data, invoices } };
}

export function invoice(id: string): Promise<Answer<Invoice>> {
  return answerTo(billing().GET('/api/v1/invoices/{id}', { params: { path: { id } } }));
}

/** What can be put on an invoice. One page holds the whole list. */
export async function prices(): Promise<Answer<Price[]>> {
  const answer = await answerTo(billing().GET('/api/v1/invoices/prices', { params: { query: { size: 100 } } }));
  return answer.ok ? { ok: true, data: answer.data.content } : answer;
}

async function find(query: {
  patientId?: string;
  status?: InvoiceStatus[];
  page: number;
}): Promise<Answer<InvoicePage>> {
  const answer = await answerTo(
    billing().GET('/api/v1/invoices', { params: { query: { ...query, size: PAGE_SIZE } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page } = answer.data;
  return { ok: true, data: { invoices: content, page: page.number, totalPages: page.totalPages } };
}

/** What is left to do about it. `today` is the day at the clinic. */
export function stateInWords(
  { status, dueOn }: Pick<Invoice, 'status' | 'dueOn'>,
  today: string,
  t: Speak,
  times: Pick<ClinicTimes, 'dateOnly'>,
): string {
  switch (status) {
    case 'DRAFT':
      return t('invoiceState.draft');
    case 'PAID':
      return t('invoiceState.paid');
    case 'VOID':
      return t('invoiceState.void');
    case 'ISSUED':
      if (dueOn === null) {
        return t('invoiceState.due');
      }
      return t(isLate({ status, dueOn }, today) ? 'invoiceState.late' : 'invoiceState.dueOn', {
        date: times.dateOnly(dueOn),
      });
  }
}

export function isLate({ status, dueOn }: Pick<Invoice, 'status' | 'dueOn'>, today: string): boolean {
  return status === 'ISSUED' && dueOn !== null && dueOn < today;
}
