// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { hold, release } from '@/app/(signed-in)/book/actions';
import type { Problem } from '@/lib/answer';
import { act, render, screen, waitFor, within } from '../../test/react';
import { SlotPicker } from './slot-picker';

const refresh = vi.fn();
vi.mock('next/navigation', () => ({ useRouter: () => ({ refresh }) }));
vi.mock('@/app/(signed-in)/book/actions', () => ({ hold: vi.fn(), release: vi.fn() }));

const NINE = { start: '2026-12-24T08:00:00Z', end: '2026-12-24T08:30:00Z', time: '9:00' };
const DAYS = [
  { name: 'Thu 24 Dec', slots: [NINE, { start: '2026-12-24T08:30:00Z', end: '2026-12-24T09:00:00Z', time: '9:30' }] },
  { name: 'Fri 25 Dec', slots: [] },
];
const HELD = { start: NINE.start, end: NINE.end };
const problem = (status: number, detail: string): Problem => ({ status, detail, correlationId: null });

const finish = vi.fn<Parameters<typeof SlotPicker>[0]['finish']>();

function show(asksForReason = true) {
  render(
    <SlotPicker
      practitionerId="p1"
      practitionerName="Dr Lena Moreau"
      days={DAYS}
      finish={finish}
      finishLabel="Book this time"
      asksForReason={asksForReason}
    />,
  );
}

const keptFor = (seconds: number) => ({
  ok: true as const,
  data: { expiresAt: new Date(Date.now() + seconds * 1000).toISOString() },
});

async function pickNine() {
  await userEvent.click(screen.getByRole('button', { name: 'Thu 24 Dec at 9:00' }));
  return screen.findByRole('dialog');
}

beforeEach(() => {
  vi.mocked(hold).mockReset().mockResolvedValue(keptFor(300));
  vi.mocked(release).mockReset().mockResolvedValue();
  finish.mockReset().mockResolvedValue(undefined);
  refresh.mockReset();
});

describe('the free times', () => {
  it('are buttons named by day and time, and a day without any says so', () => {
    show();

    expect(screen.getAllByRole('button').map((one) => one.getAttribute('aria-label'))).toEqual([
      'Thu 24 Dec at 9:00',
      'Thu 24 Dec at 9:30',
    ]);
    expect(screen.getByText('Nothing free')).toBeInTheDocument();
  });

  it('say so when someone else was faster, and load what is free now', async () => {
    vi.mocked(hold).mockResolvedValue({ ok: false, problem: problem(409, 'That slot was just taken') });
    show();

    await userEvent.click(screen.getByRole('button', { name: 'Thu 24 Dec at 9:00' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That slot was just taken');
    expect(refresh).toHaveBeenCalledOnce();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});

describe('a picked time', () => {
  it('is kept, counted down and booked with the reason', async () => {
    show();

    const dialog = await pickNine();
    expect(hold).toHaveBeenCalledWith('p1', HELD);
    expect(dialog).toHaveAccessibleName('Thu 24 Dec at 9:00');
    expect(within(dialog).getByRole('timer')).toHaveTextContent(/Kept for you for [45]:\d\d/);
    await userEvent.type(within(dialog).getByRole('textbox'), 'A cough');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Book this time' }));

    await waitFor(() => expect(finish).toHaveBeenCalledOnce());
    const [practitioner, slot, form] = finish.mock.calls[0] ?? [];
    expect([practitioner, slot, form?.get('reason')]).toEqual(['p1', HELD, 'A cough']);
  });

  it('goes back at once when it is let go, with the button or the Escape key', async () => {
    show();

    await userEvent.click(within(await pickNine()).getByRole('button', { name: 'Pick another time' }));
    await waitFor(() => expect(release).toHaveBeenCalledWith('p1', HELD));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    const dialog = await pickNine();
    act(() => {
      dialog.dispatchEvent(new Event('cancel', { cancelable: true }));
    });
    await waitFor(() => expect(release).toHaveBeenCalledTimes(2));
  });

  it('is gone when its time runs out', async () => {
    vi.mocked(hold).mockResolvedValue(keptFor(1));
    show();
    await pickNine();

    expect(await screen.findByRole('alert', {}, { timeout: 3000 })).toHaveTextContent('Please pick one again');
    expect(refresh).toHaveBeenCalledOnce();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('keeps what was typed when booking fails for a moment', async () => {
    finish.mockResolvedValue(problem(503, 'Please try again in a moment'));
    show();
    const dialog = await pickNine();
    await userEvent.type(within(dialog).getByRole('textbox'), 'A cough');

    await userEvent.click(within(dialog).getByRole('button', { name: 'Book this time' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent('Please try again in a moment');
    expect(within(dialog).getByRole('textbox')).toHaveValue('A cough');
    expect(refresh).not.toHaveBeenCalled();
  });

  it('closes when booking finds the time taken', async () => {
    finish.mockResolvedValue(problem(409, 'That slot was just taken'));
    show(false);
    const dialog = await pickNine();
    expect(within(dialog).queryByRole('textbox')).not.toBeInTheDocument();

    await userEvent.click(within(dialog).getByRole('button', { name: 'Book this time' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That slot was just taken');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(refresh).toHaveBeenCalledOnce();
  });
});
