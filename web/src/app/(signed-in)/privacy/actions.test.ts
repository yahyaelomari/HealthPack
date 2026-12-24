import { beforeEach, expect, it, vi } from 'vitest';
import { revalidatePath } from 'next/cache';
import { answerTo } from '@/lib/gateway';
import { decideAboutAssistant } from './actions';

const calls = vi.hoisted(() => ({ PUT: vi.fn(), DELETE: vi.fn() }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
vi.mock('@/lib/gateway', () => ({ answerTo: vi.fn(), identity: () => calls }));

function decision(value: string): FormData {
  const form = new FormData();
  form.set('decision', value);
  return form;
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(answerTo).mockResolvedValue({ ok: true, data: undefined });
});

it('allows only when the patient said so, and names no patient', async () => {
  await decideAboutAssistant(null, decision('allow'));
  expect(calls.PUT).toHaveBeenCalledWith('/api/v1/consents/{scope}', { params: { path: { scope: 'AI_ASSISTANT' } } });
  expect(calls.DELETE).not.toHaveBeenCalled();
  expect(revalidatePath).toHaveBeenCalledWith('/privacy');
});

it.each(['withdraw', 'anything else'])('takes it back for "%s"', async (value) => {
  await decideAboutAssistant(null, decision(value));
  expect(calls.DELETE).toHaveBeenCalledOnce();
  expect(calls.PUT).not.toHaveBeenCalled();
});

it('hands a problem to the page, which then still shows what is true', async () => {
  const problem = { status: 503, detail: 'Please try again', correlationId: null };
  vi.mocked(answerTo).mockResolvedValue({ ok: false, problem });
  expect(await decideAboutAssistant(null, decision('allow'))).toEqual(problem);
  expect(revalidatePath).not.toHaveBeenCalled();
});
