// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { findConcepts } from '@/lib/concepts';
import { type Interaction, prescribe } from '../actions';
import { Prescribe } from './prescribe';

vi.mock('@/lib/concepts', () => ({ findConcepts: vi.fn() }));
vi.mock('../actions', () => ({ prescribe: vi.fn() }));

const SILDENAFIL = { code: '312950', display: 'sildenafil 50 MG', unit: null };
const interaction = (severity: Interaction['severity']): Interaction => ({
  severity,
  effect: 'The blood pressure can fall to a dangerous level',
  drug: { code: '312950', display: 'sildenafil 50 MG', ingredient: 'sildenafil' },
  otherDrug: { code: '198039', display: 'nitroglycerin 0.4 MG', ingredient: 'nitroglycerin' },
});
const problem = (status: number, detail: string) => ({ status, detail, correlationId: null });

async function fillIn() {
  render(<Prescribe id="e1" />);
  await userEvent.type(screen.getByRole('combobox', { name: 'Drug' }), 'silde');
  await userEvent.click(await screen.findByRole('option', { name: SILDENAFIL.display }));
  await userEvent.type(screen.getByLabelText('How to take it'), '1 tablet');
  await userEvent.click(screen.getByRole('button', { name: 'Prescribe' }));
}

beforeEach(() => {
  vi.mocked(prescribe).mockReset();
  vi.mocked(findConcepts).mockReset().mockResolvedValue({ ok: true, data: [SILDENAFIL] });
});

it('prescribes, says so, and starts empty again', async () => {
  vi.mocked(prescribe).mockResolvedValue({ prescribed: SILDENAFIL.display, warnings: [] });

  await fillIn();

  expect(await screen.findByText('Prescribed: sildenafil 50 MG')).toBeInTheDocument();
  const sent = vi.mocked(prescribe).mock.calls[0]?.[1];
  expect(['code', 'dosage', 'quantity', 'refills'].map((name) => sent?.get(name))).toEqual([
    '312950',
    '1 tablet',
    '30',
    '0',
  ]);
  expect(screen.getByLabelText('How to take it')).toHaveValue('');
});

it('shows what to keep an eye on', async () => {
  vi.mocked(prescribe).mockResolvedValue({ prescribed: SILDENAFIL.display, warnings: [interaction('MAJOR')] });

  await fillIn();

  expect(await screen.findByRole('heading', { name: 'Keep an eye on this' })).toBeInTheDocument();
  expect(screen.getByText(/sildenafil 50 MG and nitroglycerin 0.4 MG/)).toBeInTheDocument();
});

it('stops a dangerous combination, and goes on only with a reason', async () => {
  vi.mocked(prescribe).mockResolvedValueOnce({
    prescribed: null,
    problem: problem(422, 'send the reason as overrideReason'),
    interactions: [interaction('CONTRAINDICATED')],
  });
  await fillIn();
  expect(await screen.findByRole('alert')).toHaveTextContent('Not prescribed: these must not be taken together');
  expect(screen.getByLabelText('How to take it')).toHaveValue('1 tablet');
  const anyway = screen.getByRole('button', { name: 'Prescribe it in spite of the danger' });

  await userEvent.click(anyway);
  expect(prescribe).toHaveBeenCalledTimes(1);

  vi.mocked(prescribe).mockResolvedValueOnce({ prescribed: SILDENAFIL.display, warnings: [] });
  await userEvent.type(screen.getByLabelText(/Why is it needed anyway/), 'The nitroglycerin was stopped');
  await userEvent.click(anyway);

  expect(await screen.findByText('Prescribed: sildenafil 50 MG')).toBeInTheDocument();
  expect(vi.mocked(prescribe).mock.calls[1]?.[1].get('overrideReason')).toBe('The nitroglycerin was stopped');
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});

it('asks again when another drug turns up that the reason was not about', async () => {
  const refusal = (...interactions: Interaction[]) => ({ prescribed: null, problem: problem(422, ''), interactions });
  const known = interaction('CONTRAINDICATED');
  const added = { ...known, otherDrug: { code: '1', display: 'riociguat 1 MG', ingredient: 'riociguat' } };
  const about = (call: number) => vi.mocked(prescribe).mock.calls[call]?.[1].getAll('overrideDrugs');
  const anyway = () => screen.getByRole('button', { name: 'Prescribe it in spite of the danger' });
  const reason = () => screen.getByLabelText(/Why is it needed anyway/);
  vi.mocked(prescribe).mockResolvedValueOnce(refusal(known));
  await fillIn();
  await userEvent.type(await screen.findByLabelText(/Why is it needed anyway/), 'The nitroglycerin was stopped');
  expect(screen.queryByText(/didn’t cover/)).not.toBeInTheDocument();

  vi.mocked(prescribe).mockResolvedValueOnce(refusal(known, added));
  await userEvent.click(anyway());

  expect(await screen.findByText(/Your reason didn’t cover riociguat 1 MG/)).toBeInTheDocument();
  expect(screen.getAllByRole('listitem')).toHaveLength(2);
  expect(reason()).toHaveValue('');
  await userEvent.click(anyway());
  expect(prescribe).toHaveBeenCalledTimes(2);

  vi.mocked(prescribe).mockResolvedValueOnce({ prescribed: SILDENAFIL.display, warnings: [] });
  await userEvent.type(reason(), 'Both were stopped');
  await userEvent.click(anyway());

  expect(await screen.findByText('Prescribed: sildenafil 50 MG')).toBeInTheDocument();
  expect([about(0), about(1), about(2)]).toEqual([[], ['198039'], ['198039', '1']]);
});

it('forgets the danger when another drug is chosen', async () => {
  vi.mocked(prescribe).mockResolvedValueOnce({
    prescribed: null,
    problem: problem(422, ''),
    interactions: [interaction('CONTRAINDICATED')],
  });
  await fillIn();
  await screen.findByRole('alert');

  await userEvent.type(screen.getByRole('combobox'), ' 2');
  await userEvent.click(await screen.findByRole('option'));

  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Prescribe' })).toBeInTheDocument();
});

it('keeps everything when the service refuses for another reason', async () => {
  vi.mocked(prescribe).mockResolvedValue({
    prescribed: null,
    problem: problem(503, 'The check is not possible right now'),
    interactions: [],
  });

  await fillIn();

  expect(await screen.findByRole('alert')).toHaveTextContent('The check is not possible right now');
  expect(screen.getByRole('combobox')).toHaveValue(SILDENAFIL.display);
});
