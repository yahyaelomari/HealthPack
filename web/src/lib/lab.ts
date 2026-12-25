import 'server-only';
import type { components } from '@/api/lab';
import type { Answer } from './answer';
import { answerTo, lab } from './gateway';
import { patientNames } from './practice';

export type LabOrder = components['schemas']['LabOrderResponse'];
export type LabValue = components['schemas']['LabResultResponse'];

export interface LabOrderPage {
  orders: LabOrder[];
  page: number;
  totalPages: number;
}

/** A test without a result. The name is null when it can't be looked up. The test itself still waits. */
export interface WaitingTest extends Omit<components['schemas']['WaitingOrderResponse'], 'code'> {
  patientName: string | null;
}

export interface WaitingPage {
  tests: WaitingTest[];
  page: number;
  totalPages: number;
}

const PAGE_SIZE = 20;
/** The most the service gives at once. For one value of one patient that is years. */
const MOST_VALUES = 100;

export async function labOrdersOf(patientId: string, page: number): Promise<Answer<LabOrderPage>> {
  const answer = await answerTo(
    lab().GET('/api/v1/lab-orders', { params: { query: { patientId, page, size: PAGE_SIZE } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page: found } = answer.data;
  return { ok: true, data: { orders: content, page: found.number, totalPages: found.totalPages } };
}

/** Every patient's tests that have no result yet, in the order of the service: the most urgent first, then the oldest. */
export async function testsWaiting(page: number): Promise<Answer<WaitingPage>> {
  const answer = await answerTo(
    lab().GET('/api/v1/lab-orders/waiting', { params: { query: { page, size: PAGE_SIZE } } }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page: found } = answer.data;
  const names = await patientNames(content.map((one) => one.patientId));
  return {
    ok: true,
    data: {
      tests: content.map(({ id, patientId, display, priority, orderedAt }) => ({
        id,
        patientId,
        display,
        priority,
        orderedAt,
        patientName: names.get(patientId) ?? null,
      })),
      page: found.number,
      totalPages: found.totalPages,
    },
  };
}

/** How many tests have no result yet. */
export async function countWaiting(): Promise<Answer<number>> {
  const answer = await answerTo(lab().GET('/api/v1/lab-orders/waiting', { params: { query: { size: 1 } } }));
  return answer.ok ? { ok: true, data: answer.data.page.totalElements } : answer;
}

export async function labReport(id: string): Promise<Answer<{ order: LabOrder; values: LabValue[] }>> {
  const params = { path: { id } };
  const [order, values] = await Promise.all([
    answerTo(lab().GET('/api/v1/lab-orders/{id}', { params })),
    answerTo(lab().GET('/api/v1/lab-orders/{id}/results', { params })),
  ]);
  if (!order.ok) {
    return order;
  }
  return values.ok ? { ok: true, data: { order: order.data, values: values.data } } : values;
}

/** One value over time, newest first. */
export async function courseOf(patientId: string, code: string): Promise<Answer<LabValue[]>> {
  const answer = await answerTo(
    lab().GET('/api/v1/lab-results', { params: { query: { patientId, code, size: MOST_VALUES } } }),
  );
  return answer.ok ? { ok: true, data: answer.data.content } : answer;
}
