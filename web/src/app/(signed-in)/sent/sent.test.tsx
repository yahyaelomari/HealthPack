// @vitest-environment jsdom
import { createTranslator } from 'use-intl/core';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { LOCALE } from '@/words/languages';
import { WORDS, type Words } from '@/words/words';
import { gatewayWith, pageOf } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import SentOut from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
beforeEach(() => vi.useFakeTimers({ now: new Date('2026-12-24T22:30:00Z'), toFake: ['Date'] }));
afterEach(async () => {
  vi.useRealTimers();
  await gateway.server.close();
});

const message = (id: string, status: string, over: object = {}) => ({
  id,
  recipientType: 'PATIENT',
  recipientId: 'x1',
  template: 'APPOINTMENT_REMINDER',
  priority: 'ROUTINE',
  status,
  nextAttemptAt: '2026-12-24T22:00:00Z',
  createdAt: '2026-12-24T22:00:00Z',
  correlationId: null,
  ...over,
});
const job = (id: string, status: string, attempts: number, type = 'LAB_REPORT') => ({
  id,
  type,
  patientId: 'x1',
  status,
  attempts,
  correlationId: null,
  createdAt: '2026-12-24T21:00:00Z',
  updatedAt: '2026-12-24T21:00:00Z',
});
const failed = (count: number) => ({
  body: { content: [], page: { size: 1, number: 0, totalElements: count, totalPages: count } },
});
/** The list, and next to it the count of all that failed. */
const list = (content: object[], failures: number) => (_: string, query: URLSearchParams) =>
  query.get('size') === '1' ? failed(failures) : pageOf(content, Number(query.get('page')), 3);

const open = (query: Record<string, string> = {}) =>
  renderPage(SentOut({ params: Promise.resolve({}), searchParams: Promise.resolve(query) }));
const rows = () => within(screen.getByRole('table')).getAllByRole('row').slice(1);

describe('the messages that were sent', () => {
  it('say what they were, for whom, and what became of them', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/notifications': list(
        [
          message('m1', 'PENDING', { nextAttemptAt: '2026-12-25T07:00:00Z' }),
          message('m2', 'PENDING', { template: 'CHAT_MESSAGE' }),
          message('m3', 'SENT', { template: 'LAB_RESULT_CRITICAL', recipientType: 'PRACTITIONER', recipientId: 'c1' }),
          message('m4', 'FAILED'),
          message('m5', 'EXPIRED'),
          message('m6', 'SUPPRESSED'),
        ],
        2,
      ),
    });
    await open();

    const [waits, going, sent, wrong, late, unwanted] = rows();
    expect(waits).toHaveTextContent(/24 Dec 2026, 22:00.*Reminder of an appointment.*Waits until Friday,? 25 December at 7:00/);
    expect(going).toHaveTextContent(/New chat message.*On its way/);
    expect(sent).toHaveTextContent(/Dangerous lab value.*Sent/);
    expect(within(sent as HTMLElement).getByRole('link', { name: 'The practitioner' })).toHaveAttribute('href', '/practitioners/c1');
    expect(within(wrong as HTMLElement).getByRole('link', { name: 'The patient' })).toHaveAttribute('href', '/patients/x1');
    expect(wrong).toHaveTextContent('Not sent. Every try failed, or there is no address');
    expect(late).toHaveTextContent('Not sent. It was too late to be useful');
    expect(unwanted).toHaveTextContent('Not sent. This person doesn’t want such messages');

    expect(screen.getByText('2 messages could not be sent')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Show what failed' })).toHaveAttribute('href', '/sent?status=FAILED');
    expect(screen.getByRole('link', { name: 'Messages' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('link', { name: 'Documents' })).toHaveAttribute('href', '/sent?what=documents');
  });

  it('can be only those in one state, page by page', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/notifications': list([message('m4', 'FAILED')], 2) });
    await open({ status: 'FAILED', page: '2' });

    expect(gateway.asked()).toEqual(['GET /api/v1/notifications?status=FAILED&page=1&size=20']);
    expect(screen.getByLabelText('State')).toHaveValue('FAILED');
    expect(screen.queryByText(/could not be sent/)).not.toBeInTheDocument();
    const pages = within(screen.getByRole('navigation', { name: 'Pages' })).getAllByRole('link');
    expect(pages.map((one) => one.getAttribute('href'))).toEqual(['/sent?status=FAILED&page=1', '/sent?status=FAILED&page=3']);
  });

  it('say so when there are none, or when nobody answers', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/notifications': list([], 0) });
    const { unmount } = await open();
    expect(screen.getByText('Nothing yet.')).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Show what failed' })).not.toBeInTheDocument();
    unmount();
    await gateway.server.close();

    gateway = await gatewayWith({ 'GET /api/v1/notifications': { status: 503 } });
    await open();
    expect(screen.getByRole('alert')).toHaveTextContent('does not answer right now');
    expect(screen.queryByText('Nothing yet.')).not.toBeInTheDocument();
  });
});

describe('the documents that were made', () => {
  it('say how often it was tried', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/documents/jobs': list(
        [job('j1', 'PENDING', 0), job('j2', 'PENDING', 2), job('j3', 'COMPLETE', 1, 'RECEIPT'), job('j4', 'FAILED', 4)],
        1,
      ),
    });
    await open({ what: 'documents' });

    const [fresh, again, ready, wrong] = rows();
    expect(fresh).toHaveTextContent(/Lab report.*Being made$/);
    expect(again).toHaveTextContent('Being made. 2 tries failed so far');
    expect(ready).toHaveTextContent(/Receipt.*Ready/);
    expect(within(ready as HTMLElement).getByRole('link', { name: 'The patient' })).toHaveAttribute('href', '/patients/x1');
    expect(wrong).toHaveTextContent('Could not be made. Tried 4 times');
    expect(screen.getByText('1 document could not be made')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Show what failed' })).toHaveAttribute('href', '/sent?what=documents&status=FAILED');
    expect(within(screen.getByLabelText('State')).getAllByRole('option')).toHaveLength(4);
  });
});

it('counts in Arabic as Arabic does', () => {
  const t = createTranslator<Words>({ locale: LOCALE.ar, messages: WORDS.ar });

  expect(t('office.sent.failed.messages', { count: 1 })).toBe('تعذّر إرسال رسالة واحدة');
  expect(t('office.sent.failed.messages', { count: 2 })).toBe('تعذّر إرسال رسالتين');
  expect(t('office.sent.failed.messages', { count: 11 })).toBe('تعذّر إرسال 11 رسالة');
  expect(t('office.sent.document.FAILED', { count: 4 })).toBe('تعذّر إنشاؤها بعد 4 محاولات');
});
