import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf } from '../../test/gateway';
import { failedOf, hrefOf, jobsIn, messagesIn, soughtIn } from './sent';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

describe('the address of what was sent', () => {
  it('keeps the kind and the state', () => {
    expect(hrefOf(soughtIn({}))).toBe('/sent');
    expect(hrefOf(soughtIn({ status: 'EXPIRED' }), 3)).toBe('/sent?status=EXPIRED&page=3');
    expect(hrefOf(soughtIn({ what: 'documents', status: 'FAILED' }))).toBe('/sent?what=documents&status=FAILED');
  });

  it('leaves out what makes no sense', () => {
    expect(soughtIn({ what: 'parcels', status: 'LOST' })).toEqual({ what: 'messages', status: undefined });
    expect(soughtIn({ what: 'documents', status: 'SENT' }), 'a state of messages').toEqual({ what: 'documents', status: undefined });
    expect(soughtIn({ status: ['SENT', 'FAILED'] })).toEqual({ what: 'messages', status: undefined });
  });
});

describe('the lists', () => {
  afterEach(() => gateway.server.close());

  it('are asked for one page of one state', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/notifications': pageOf([]), 'GET /api/v1/documents/jobs': pageOf([]) });
    await messagesIn('FAILED', 2);
    await jobsIn(undefined, 0);

    expect(gateway.asked()).toEqual([
      'GET /api/v1/notifications?status=FAILED&page=2&size=20',
      'GET /api/v1/documents/jobs?page=0&size=20',
    ]);
  });

  it('are counted without being read', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/notifications': { status: 503 },
      'GET /api/v1/documents/jobs': { body: { content: [], page: { size: 1, number: 0, totalElements: 7, totalPages: 7 } } },
    });

    expect(await failedOf('documents')).toEqual({ ok: true, data: 7 });
    expect(await failedOf('messages')).toMatchObject({ ok: false, problem: { status: 503 } });
    expect(gateway.asked()[0]).toBe('GET /api/v1/documents/jobs?status=FAILED&page=0&size=1');
  });
});
