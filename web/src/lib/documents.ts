import 'server-only';
import type { components } from '@/api/document';
import type { Answer } from './answer';
import { answerTo, documents } from './gateway';

export type StoredDocument = components['schemas']['DocumentResponse'];

export interface DocumentPage {
  documents: StoredDocument[];
  page: number;
  totalPages: number;
}

const PAGE_SIZE = 20;

export async function documentsOf(patientId: string, page: number): Promise<Answer<DocumentPage>> {
  const answer = await answerTo(
    documents().GET('/api/v1/documents', { params: { query: { patientId, page, size: PAGE_SIZE } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page: found } = answer.data;
  return { ok: true, data: { documents: content, page: found.number, totalPages: found.totalPages } };
}

/** An address that opens the file for a few minutes, without a login. */
export async function linkTo(id: string): Promise<Answer<string>> {
  const answer = await answerTo(documents().POST('/api/v1/documents/{id}/link', { params: { path: { id } } }));
  return answer.ok ? { ok: true, data: answer.data.url } : answer;
}

const NAMES: Record<StoredDocument['type'], string> = {
  APPOINTMENT_CONFIRMATION: 'Appointment confirmation',
  LAB_REPORT: 'Lab report',
  PRESCRIPTION: 'Prescription',
  INVOICE: 'Invoice',
  RECEIPT: 'Receipt',
};

export function documentName(type: StoredDocument['type']): string {
  return NAMES[type];
}
