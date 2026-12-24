import { revalidatePath } from 'next/cache';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../../../test/gateway';
import { addLine, answerClaim, issue, markVoid, removeLine, submitClaim } from './actions';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));

const DONE = { body: { id: 'i1' } };

function form(values: Record<string, string>) {
  const data = new FormData();
  Object.entries(values).forEach(([name, value]) => data.set(name, value));
  return data;
}

const received = () => gateway.server.received.map(({ body }) => (body === '' ? null : JSON.parse(body)));

beforeEach(() => {
  vi.mocked(revalidatePath).mockReset();
});
afterEach(() => gateway.server.close());

describe('an administrator', () => {
  it('changes a draft, issues it and makes it void', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/invoices/i1/lines': DONE,
      'DELETE /api/v1/invoices/i1/lines/l1': DONE,
      'POST /api/v1/invoices/i1/issue': DONE,
      'POST /api/v1/invoices/i1/void': DONE,
    });

    expect(await addLine('i1', null, form({ code: 'LAB-DRAW', quantity: '2' }))).toBeNull();
    expect(await removeLine('i1', 'l1')).toBeNull();
    expect(await issue('i1')).toBeNull();
    expect(await markVoid('i1', null, form({ reason: '  Charged twice ' }))).toBeNull();

    expect(gateway.asked()).toEqual([
      'POST /api/v1/invoices/i1/lines',
      'DELETE /api/v1/invoices/i1/lines/l1',
      'POST /api/v1/invoices/i1/issue',
      'POST /api/v1/invoices/i1/void',
    ]);
    expect(received()).toEqual([{ code: 'LAB-DRAW', quantity: 2 }, null, null, { reason: 'Charged twice' }]);
    expect(revalidatePath).toHaveBeenCalledTimes(4);
  });

  it('asks an insurer to pay and enters the answer', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/invoices/i1/claims': DONE,
      'POST /api/v1/claims/c1/answer': DONE,
      'POST /api/v1/claims/c2/answer': DONE,
    });

    await submitClaim('i1', null, form({ insurer: ' Example Care ', memberNumber: ' M-1 ' }));
    await answerClaim('c1', null, form({ decision: 'ACCEPTED', covered: '60.5', reason: ' ' }));
    await answerClaim('c2', null, form({ decision: 'DENIED', covered: '60.5', reason: 'Not insured' }));

    expect(received()).toEqual([
      { insurer: 'Example Care', memberNumber: 'M-1' },
      { decision: 'ACCEPTED', coveredCents: 6050, reason: null },
      { decision: 'DENIED', coveredCents: null, reason: 'Not insured' },
    ]);
  });

  it("gets the service's own words when it refuses, and the page stays as it is", async () => {
    gateway = await gatewayWith({
      'POST /api/v1/invoices/i1/issue': { status: 409, body: { detail: 'Invoice i1 is VOID and can’t be issued' } },
    });

    expect(await issue('i1')).toMatchObject({ status: 409, detail: 'Invoice i1 is VOID and can’t be issued' });
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});
