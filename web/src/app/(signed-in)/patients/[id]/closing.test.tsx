// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { RecordDeath } from '../../records/[id]/record-death';
import { recordDeath, setActive } from '../actions';
import { CloseRecord } from './close-record';

vi.mock('../actions', () => ({ recordDeath: vi.fn(), setActive: vi.fn() }));

it('closes a record, or opens it again', async () => {
  vi.mocked(setActive).mockResolvedValue(null);
  const { rerender } = render(<CloseRecord id="x1" active />);

  await userEvent.click(screen.getByText('Close this record'));
  await userEvent.click(screen.getByRole('button', { name: 'Close the record' }));
  expect(setActive).toHaveBeenLastCalledWith('x1', false, null, expect.any(FormData));

  // A second click of a slow double click lands on nothing, and not on the button that takes it back
  rerender(<CloseRecord id="x1" active={false} />);
  expect(screen.getByRole('group')).not.toHaveAttribute('open');
  await userEvent.click(screen.getByText('Open this record again'));
  await userEvent.click(screen.getByRole('button', { name: 'Open the record' }));
  expect(setActive).toHaveBeenLastCalledWith('x1', true, null, expect.any(FormData));
});

it('says what follows before a death is recorded, and that it is recorded', async () => {
  vi.mocked(recordDeath).mockResolvedValue({ recorded: true, problem: null });
  render(<RecordDeath id="x1" name="Pat Jones" today="2026-12-24" />);

  await userEvent.click(screen.getByText('Record a death'));
  expect(screen.getByText(/appointments of Pat Jones are cancelled/)).toHaveTextContent('can’t be taken back');
  const date = screen.getByLabelText('Date of death');
  expect(date).toHaveAttribute('max', '2026-12-24');
  await userEvent.type(date, '2026-12-20');
  await userEvent.click(screen.getByRole('button', { name: 'Record the death' }));

  expect(await screen.findByRole('status')).toHaveTextContent('The death of Pat Jones is recorded');
});

it('stays open with the reason when the service refuses', async () => {
  const problem = { status: 400, detail: 'before the birth', correlationId: null };
  vi.mocked(recordDeath).mockResolvedValue({ recorded: false, problem });
  render(<RecordDeath id="x1" name="Pat Jones" today="2026-12-24" />);

  await userEvent.type(screen.getByLabelText('Date of death'), '1900-01-01');
  await userEvent.click(screen.getByRole('button', { name: 'Record the death' }));

  expect(await screen.findByRole('alert')).toHaveTextContent('before the birth');
});
