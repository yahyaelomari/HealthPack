import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { CookieJar } from '../../test/cookies';
import { redirectOf } from '../../test/gateway';
import { be, ELENA, form, good, pass, PAT, visit } from '../../test/preview';
import { cancelTest, orderTest, startVisit } from '@/app/(signed-in)/visits/actions';
import { countWaiting, testsWaiting } from '@/lib/lab';

const jar = vi.hoisted(() => ({ current: undefined as unknown }));
vi.mock('next/headers', () => ({ cookies: async () => jar.current }));
vi.mock('next/cache', () => ({ revalidatePath: () => undefined }));

let cookies: CookieJar;

beforeEach(async () => {
  cookies = await visit('dr.doe');
  jar.current = cookies;
});
afterEach(() => vi.useRealTimers());

async function order(patientId: string, tests: [code: string, priority: string][]) {
  const path = await redirectOf(startVisit({ patientId }, form({ type: 'AMBULATORY', reason: '' })));
  for (const [code, priority] of tests) {
    expect(await orderTest(path.replace('/visits/', ''), form({ code, priority }))).toBeNull();
    pass(1);
  }
}

it('gives a practitioner what waits for the laboratory, the most urgent first, then the oldest', async () => {
  const seeded = good(await countWaiting());
  await order(ELENA, [
    ['58410-2', 'ROUTINE'],
    ['24331-1', 'URGENT'],
  ]);
  await order(PAT, [
    ['24321-2', 'STAT'],
    ['24331-1', 'URGENT'],
  ]);

  const { tests, totalPages } = good(await testsWaiting(0));
  const mine = tests.filter(({ orderedAt }) => orderedAt >= '2026-12-24');
  expect(mine.map(({ patientName, priority }) => [patientName, priority])).toEqual([
    ['Pat Jones', 'STAT'],
    ['Elena Petrova', 'URGENT'],
    ['Pat Jones', 'URGENT'],
    ['Elena Petrova', 'ROUTINE'],
  ]);
  expect(tests[0]).toMatchObject({ priority: 'STAT', patientId: PAT });
  expect(totalPages).toBe(1);
  expect(good(await countWaiting())).toBe(seeded + 4);

  // What was cancelled or has its result no longer waits
  expect(await cancelTest(tests[0]?.id ?? '', form({ reason: 'Not needed' }))).toBeNull();
  expect(good(await countWaiting())).toBe(seeded + 3);
  pass(31);
  expect(good(await countWaiting())).toBe(seeded);
});

it.each(['pat.jones', 'sam.lee', 'alex.kim'])('gives %s nothing', async (username) => {
  await be(username, cookies);

  expect(await testsWaiting(0)).toMatchObject({ ok: false, problem: { status: 403 } });
});
