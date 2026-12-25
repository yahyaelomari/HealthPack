// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { goLive } from '@/lib/live';

beforeEach(() => void vi.useFakeTimers());
afterEach(() => void vi.useRealTimers());

it('asks for news in the place of a live connection, until the page is left', async () => {
  const frame = { labOrderId: 'o1' };
  const news = [{ destination: '/user/queue/alerts', frame }, { destination: '/topic/rooms.other', frame }];
  const asked = vi.fn<typeof fetch>(async () => Response.json({ news, until: '2026-12-24T08:00:00.000Z' }));
  vi.stubGlobal('fetch', asked);
  const alert = vi.fn();
  const onState = vi.fn();

  const live = goLive({ address: '', ticket: vi.fn(), listen: { '/user/queue/alerts': alert }, onState });
  await vi.advanceTimersByTimeAsync(3_000);
  expect(onState).toHaveBeenCalledExactlyOnceWith('live');
  expect(alert).toHaveBeenCalledExactlyOnceWith(frame);
  expect(live.send('/app/rooms.1.message'), 'the chat then sends it in the usual way').toBe(false);

  await vi.advanceTimersByTimeAsync(3_000);
  expect(asked).toHaveBeenLastCalledWith('/preview/news?since=2026-12-24T08%3A00%3A00.000Z');

  live.close();
  await vi.advanceTimersByTimeAsync(9_000);
  expect(asked).toHaveBeenCalledTimes(2);
  vi.unstubAllGlobals();
});
