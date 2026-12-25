import 'server-only';
import type { components as Documents } from '@/api/document';
import type { components as Notifications } from '@/api/notification';
import type { Answer } from './answer';
import { answerTo, documents, notifications } from './gateway';

export type Message = Notifications['schemas']['NotificationResponse'];
/** The work of making one document. */
export type Job = Documents['schemas']['JobResponse'];

export const MESSAGE_STATES = ['PENDING', 'SENT', 'FAILED', 'EXPIRED', 'SUPPRESSED'] as const satisfies Message['status'][];
export const JOB_STATES = ['PENDING', 'COMPLETE', 'FAILED'] as const satisfies Job['status'][];

/** What the page is asked to show. No state is every state. */
export type Sought =
  | { what: 'messages'; status?: Message['status'] | undefined }
  | { what: 'documents'; status?: Job['status'] | undefined };

const PAGE_SIZE = 20;

/** Reads the address bar. What makes no sense there is left out. */
export function soughtIn({ what, status }: Record<string, string | string[] | undefined>): Sought {
  return what === 'documents'
    ? { what, status: JOB_STATES.find((one) => one === status) }
    : { what: 'messages', status: MESSAGE_STATES.find((one) => one === status) };
}

/** The address of the page that shows this. */
export function hrefOf({ what, status }: Sought, page?: number): string {
  const query = new URLSearchParams();
  if (what === 'documents') {
    query.set('what', what);
  }
  if (status) {
    query.set('status', status);
  }
  if (page !== undefined) {
    query.set('page', String(page));
  }
  return query.size === 0 ? '/sent' : `/sent?${query}`;
}

/** Messages to patients and practitioners, newest first. The service gives neither an address nor a text. */
export const messagesIn = (status: Message['status'] | undefined, page: number, size = PAGE_SIZE) =>
  answerTo(notifications().GET('/api/v1/notifications', { params: { query: { status, page, size } } }));

/** Documents that were made or still have to be, newest first. */
export const jobsIn = (status: Job['status'] | undefined, page: number, size = PAGE_SIZE) =>
  answerTo(documents().GET('/api/v1/documents/jobs', { params: { query: { status, page, size } } }));

/** How many of all of them failed. */
export async function failedOf(what: Sought['what']): Promise<Answer<number>> {
  const answer = await (what === 'documents' ? jobsIn('FAILED', 0, 1) : messagesIn('FAILED', 0, 1));
  return answer.ok ? { ok: true, data: answer.data.page.totalElements } : answer;
}
