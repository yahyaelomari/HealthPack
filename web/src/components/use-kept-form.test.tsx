// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderToString } from 'react-dom/server';
import { expect, it, vi } from 'vitest';
import type { Problem } from '@/lib/answer';
import { useKeptForm } from './use-kept-form';

function Weight({ send }: Readonly<{ send: (form: FormData) => Promise<Problem | null> }>) {
  const { problem, busy, round, onSubmit } = useKeptForm(send);
  return (
    <form key={round} onSubmit={onSubmit}>
      <input name="weight" aria-label="Weight" />
      {problem && <p role="alert">{problem.detail}</p>}
      <button type="submit" disabled={busy}>
        Save
      </button>
    </form>
  );
}

it('can’t be sent before its scripts run, or the browser would put the values in the address', () => {
  expect(renderToString(<Weight send={vi.fn()} />)).toMatch(/<button[^>]* disabled=""/);

  render(<Weight send={vi.fn()} />);
  expect(screen.getByRole('button')).toBeEnabled();
});

it('keeps what was typed when it is refused, and is empty again when it was saved', async () => {
  const send = vi.fn().mockResolvedValueOnce({ status: 400, detail: 'Too heavy', correlationId: null });
  render(<Weight send={send} />);
  await userEvent.type(screen.getByLabelText('Weight'), '700');
  await userEvent.click(screen.getByRole('button'));
  expect(await screen.findByRole('alert')).toHaveTextContent('Too heavy');
  expect(screen.getByLabelText('Weight')).toHaveValue('700');

  send.mockResolvedValueOnce(null);
  await userEvent.click(screen.getByRole('button'));
  await vi.waitFor(() => expect(screen.getByLabelText('Weight')).toHaveValue(''));
  expect(screen.queryByRole('alert')).toBeNull();
});
