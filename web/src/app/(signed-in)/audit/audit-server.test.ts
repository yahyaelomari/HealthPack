import { revalidatePath } from 'next/cache';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../../../test/gateway';
import { checkNow } from './actions';
import { GET } from './patients/[id]/export/route';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
beforeEach(() => {
  vi.mocked(revalidatePath).mockReset();
});
afterEach(() => gateway.server.close());

const download = (id: string) => GET(new Request('http://x'), { params: Promise.resolve({ id }) });

describe('checking the log', () => {
  it('shows the page again with what was found', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/audit/verification': { body: { intact: true } } });

    expect(await checkNow()).toBeNull();
    expect(revalidatePath).toHaveBeenCalledWith('/audit');
  });

  it('says why it could not', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/audit/verification': { status: 403, body: { detail: 'Only for ADMIN' } } });

    expect(await checkNow()).toMatchObject({ detail: 'Only for ADMIN' });
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});

describe('the history of a patient as a file', () => {
  it('is passed on as it comes, and never kept in a cache', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/audit/patients/x1/export': { body: 'time,what' } });

    const response = await download('x1');

    expect(await response.text()).toContain('time,what');
    expect(response.headers.get('Content-Type')).toBe('text/csv; charset=utf-8');
    expect(response.headers.get('Content-Disposition')).toBe('attachment; filename="healthpack-history.csv"');
    expect(response.headers.get('Cache-Control')).toBe('no-store');
  });

  it('leads back to the page when it can not be made', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/audit/patients/x1/export': { status: 503 } });

    const response = await download('x1');

    expect(response.status).toBe(307);
    expect(new URL(response.headers.get('Location') ?? '').search).toBe('?patient=x1&problem');
  });
});
