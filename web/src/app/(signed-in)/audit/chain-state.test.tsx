// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { checkNow } from './actions';
import { ChainState } from './chain-state';

vi.mock('./actions', () => ({ checkNow: vi.fn() }));
beforeEach(() => vi.mocked(checkNow).mockReset().mockResolvedValue(null));
afterEach(cleanup);

const WHEN = 'Wednesday 23 December at 2:00';

describe('the state of the log', () => {
  it('is good when every entry fits the one before', () => {
    render(<ChainState check={{ when: WHEN, entries: 1234, brokenAt: null, problem: null }} />);

    expect(screen.getByText('Nothing was changed or removed.')).toBeTruthy();
    expect(screen.getByRole('region').textContent).toContain(`1,234 entries checked on ${WHEN}.`);
    expect(screen.getByRole('region').dataset.broken).toBe('false');
  });

  it('names the first entry that is wrong', () => {
    render(<ChainState check={{ when: WHEN, entries: 123, brokenAt: 124, problem: 'missing' }} />);

    expect(screen.getByText('Entry 124 is missing.')).toBeTruthy();
    expect(screen.getByRole('region').textContent).toContain('The 123 entries before it can be trusted.');
    expect(screen.getByRole('region').dataset.broken).toBe('true');
  });

  it('is unknown before the first check', () => {
    render(<ChainState check={null} />);

    expect(screen.getByText('The log hasn’t been checked yet.')).toBeTruthy();
    expect(screen.getByRole('region').dataset.broken).toBe('false');
  });

  it('can be checked at once, and says so when that fails', async () => {
    vi.mocked(checkNow).mockResolvedValue({ status: 503, detail: 'Please try again.', correlationId: null });
    render(<ChainState check={null} />);

    fireEvent.click(screen.getByRole('button', { name: 'Check now' }));

    expect((await screen.findByRole('alert')).textContent).toBe('Please try again.');
    expect(checkNow).toHaveBeenCalledOnce();
  });
});
