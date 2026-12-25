// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { act, render, screen } from '../../test/react';
import { LiveRecord } from './live-record';

const refresh = vi.fn();
const router = { refresh };
vi.mock('next/navigation', () => ({ useRouter: () => router }));

const close = vi.fn();
const addresses: string[] = [];
let source: EventTarget & { readyState: number };
/** jsdom has none. */
function fakeSource(address: string) {
  addresses.push(address);
  source = Object.assign(new EventTarget(), { close, readyState: 1 });
  return source;
}
fakeSource.CLOSED = 2;
const hear = (type: string, data?: string) => act(() => source.dispatchEvent(new MessageEvent(type, { data })));
const aMomentLater = () => act(() => vi.advanceTimersByTimeAsync(500));
/** What a browser does when the connection ends: 0 is that it connects again by itself, 2 that it has given up. */
const lose = (readyState: 0 | 2) => {
  source.readyState = readyState;
  hear('error');
};
const lookAway = (hidden: boolean) => {
  vi.spyOn(document, 'hidden', 'get').mockReturnValue(hidden);
  act(() => document.dispatchEvent(new Event('visibilitychange')));
};

beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('EventSource', fakeSource);
  refresh.mockReset();
  close.mockReset();
  addresses.length = 0;
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

it('reads the page again once for everything that changed together, and says what it was', async () => {
  render(<LiveRecord patientId="x1" />);
  expect(addresses).toEqual(['/records/x1/changes']);
  expect(screen.getByRole('status')).toBeEmptyDOMElement();

  hear('listening');
  hear('changed', 'LAB_VALUES');
  hear('changed', 'TIMELINE');
  hear('changed', 'LAB_VALUES');
  await aMomentLater();

  expect(refresh).toHaveBeenCalledTimes(1);
  expect(screen.getByRole('status')).toHaveTextContent('New since you opened this page: the lab values and what happened');
});

it('reads the page again after the connection was lost, because something may have been missed', async () => {
  render(<LiveRecord patientId="x1" />);
  hear('listening');
  await aMomentLater();
  expect(refresh).not.toHaveBeenCalled();

  lose(0);
  // Connected, but a service is down, so nobody has said yet that it listens. The page keeps what it shows
  hear('open');
  await aMomentLater();
  expect(refresh).not.toHaveBeenCalled();

  hear('listening');
  await aMomentLater();
  expect(refresh).toHaveBeenCalledTimes(1);
});

it('connects again itself when the browser has given up', async () => {
  render(<LiveRecord patientId="x1" />);
  lose(2);
  await aMomentLater();
  expect(addresses).toHaveLength(1);

  await act(() => vi.advanceTimersByTimeAsync(30_000));

  expect(addresses).toHaveLength(2);
});

it('leaves the connections to the pages that somebody looks at', async () => {
  render(<LiveRecord patientId="x1" />);
  hear('listening');
  lookAway(true);
  expect(close).not.toHaveBeenCalled(); // it goes on listening as long as it may

  lose(0);
  expect(close).toHaveBeenCalledTimes(1);
  await act(() => vi.advanceTimersByTimeAsync(60_000));
  expect(addresses).toHaveLength(1);

  lookAway(false);
  expect(addresses).toHaveLength(2);
  hear('listening');
  await aMomentLater();
  expect(refresh).toHaveBeenCalledTimes(1);
});

it('ignores a part that this version does not know', async () => {
  render(<LiveRecord patientId="x1" />);
  hear('changed', 'SOMETHING_NEW');
  await aMomentLater();

  expect(refresh).not.toHaveBeenCalled();
  expect(screen.getByRole('status')).toBeEmptyDOMElement();
});

it('stops for good when it is refused, and when the page is left', async () => {
  const { unmount } = render(<LiveRecord patientId="x1" />);
  hear('refused', '-');
  expect(close).toHaveBeenCalledTimes(1);

  lookAway(true);
  lookAway(false);
  expect(addresses).toHaveLength(1);
  unmount();

  render(<LiveRecord patientId="x2" />).unmount();
  expect(close).toHaveBeenCalledTimes(2);
  lookAway(false);
  await aMomentLater();
  expect(addresses).toHaveLength(2);
  expect(refresh).not.toHaveBeenCalled();
});
