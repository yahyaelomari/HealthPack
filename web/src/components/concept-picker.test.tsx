// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { findConcepts } from '@/lib/concepts';
import { ConceptPicker } from './concept-picker';

vi.mock('@/lib/concepts', () => ({ findConcepts: vi.fn() }));

const HEART_RATE = { code: '8867-4', display: 'Heart rate', unit: '/min' };
const HEART_RHYTHM = { code: '8884-9', display: 'Heart rhythm', unit: null };

function show() {
  const onChoose = vi.fn();
  const { container } = render(
    <form>
      <ConceptPicker kind="MEASUREMENT" label="What" onChoose={onChoose} />
    </form>,
  );
  const form = container.querySelector('form') as HTMLFormElement;
  return { onChoose, form, code: () => new FormData(form).get('code') };
}

beforeEach(() => {
  vi.mocked(findConcepts).mockReset().mockResolvedValue({ ok: true, data: [HEART_RATE, HEART_RHYTHM] });
});

it('takes what was chosen with the mouse, and sends its code', async () => {
  const { onChoose, form, code } = show();
  const field = screen.getByRole('combobox', { name: 'What' });

  await userEvent.type(field, 'heart');
  await userEvent.click(await screen.findByRole('option', { name: 'Heart rate' }));

  expect(findConcepts).toHaveBeenCalledExactlyOnceWith('MEASUREMENT', 'heart');
  expect(field).toHaveValue('Heart rate');
  expect(code()).toBe('8867-4');
  expect(onChoose).toHaveBeenCalledWith(HEART_RATE);
  expect(form.checkValidity()).toBe(true);
  expect(screen.queryByRole('option')).not.toBeInTheDocument();
});

it('works with the keyboard alone', async () => {
  const { code } = show();
  await userEvent.type(screen.getByRole('combobox'), 'heart');
  await screen.findAllByRole('option');

  await userEvent.keyboard('{ArrowDown}{ArrowDown}{ArrowDown}{ArrowUp}');
  expect(screen.getByRole('option', { selected: true })).toHaveTextContent('Heart rhythm');
  await userEvent.keyboard('{Enter}');

  expect(code()).toBe('8884-9');
});

it('does not take words that were typed but not chosen', async () => {
  const { form, code } = show();
  const field = screen.getByRole('combobox');
  await userEvent.type(field, 'heart');
  await userEvent.click(await screen.findByRole('option', { name: 'Heart rate' }));

  await userEvent.type(field, 's');

  expect(code()).toBe('');
  expect(form.checkValidity()).toBe(false);
});

it('closes the list with Escape and when the field is left', async () => {
  show();
  const field = screen.getByRole('combobox');
  await userEvent.type(field, 'heart');
  await screen.findAllByRole('option');
  await userEvent.keyboard('{Escape}');
  expect(screen.queryByRole('option')).not.toBeInTheDocument();

  await userEvent.type(field, ' r');
  await screen.findAllByRole('option');
  await userEvent.tab();
  expect(screen.queryByRole('option')).not.toBeInTheDocument();
});

it('says when nothing was found, and when nobody answers', async () => {
  vi.mocked(findConcepts).mockResolvedValueOnce({ ok: true, data: [] });
  show();
  const field = screen.getByRole('combobox');
  await userEvent.type(field, 'xyz');
  expect(await screen.findByText('Nothing found. Try another word.')).toBeInTheDocument();

  vi.mocked(findConcepts).mockResolvedValueOnce({
    ok: false,
    problem: { status: 503, detail: 'No answer right now', correlationId: null },
  });
  await userEvent.type(field, 'z');
  expect(await screen.findByRole('alert')).toHaveTextContent('No answer right now');
});

it('asks nothing for one or two letters', async () => {
  show();
  await userEvent.type(screen.getByRole('combobox'), 'he');
  await new Promise((done) => setTimeout(done, 300));

  expect(findConcepts).not.toHaveBeenCalled();
});
