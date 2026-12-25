// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { Claim } from '@/lib/payments';
import { render, screen } from '../../../../../test/react';
import { answerClaim, submitClaim } from '../actions';
import { Claims, SubmitClaim } from './claims';

vi.mock('../actions', () => ({ answerClaim: vi.fn(), submitClaim: vi.fn() }));

const claim: Claim = {
  id: 'c1',
  invoiceId: 'i1',
  status: 'OPEN',
  insurer: 'Example Care',
  memberNumber: 'M-1',
  coveredCents: null,
  reason: null,
  submittedAt: '2026-12-23T10:00:00Z',
  answeredAt: null,
};
const refused = { status: 409, detail: 'The patient is paying right now', correlationId: null };

beforeEach(() => {
  vi.mocked(answerClaim).mockReset().mockResolvedValue(null);
  vi.mocked(submitClaim).mockReset().mockResolvedValue(null);
});

it('keeps what was typed when the claim is refused', async () => {
  vi.mocked(submitClaim).mockResolvedValue(refused);
  render(<SubmitClaim id="i1" />);
  await userEvent.click(screen.getByText('Ask an insurer to pay'));
  await userEvent.type(screen.getByLabelText('Insurer'), 'Example Care');
  await userEvent.type(screen.getByLabelText('The patient’s number there'), 'M-1');

  await userEvent.click(screen.getByRole('button', { name: 'Save the claim' }));

  expect(await screen.findByRole('alert')).toHaveTextContent('The patient is paying right now');
  expect(screen.getByLabelText('Insurer')).toHaveValue('Example Care');
  expect(vi.mocked(submitClaim).mock.calls[0]?.[2].get('memberNumber')).toBe('M-1');
});

it('asks for the amount when the insurer pays', async () => {
  render(<Claims claims={[claim]} currency="EUR" zone="UTC" />);
  await userEvent.type(screen.getByLabelText('How much, in EUR'), '60.5');

  await userEvent.click(screen.getByRole('button', { name: 'Save the answer' }));

  const [id, , sent] = vi.mocked(answerClaim).mock.calls[0] ?? [];
  expect([id, sent?.get('decision'), sent?.get('covered')]).toEqual(['c1', 'ACCEPTED', '60.5']);
});

it('asks for the reason when the insurer pays nothing', async () => {
  render(<Claims claims={[claim]} currency="EUR" zone="UTC" />);
  await userEvent.click(screen.getByRole('radio', { name: 'They pay nothing' }));
  expect(screen.queryByLabelText('How much, in EUR')).not.toBeInTheDocument();

  await userEvent.click(screen.getByRole('button', { name: 'Save the answer' }));
  expect(answerClaim).not.toHaveBeenCalled();

  await userEvent.type(screen.getByLabelText('Their reason, which the patient sees too'), 'Not insured');
  await userEvent.click(screen.getByRole('button', { name: 'Save the answer' }));
  expect(vi.mocked(answerClaim).mock.calls[0]?.[2].get('decision')).toBe('DENIED');
});

it('only shows an answer that is there already', () => {
  render(
    <Claims
      claims={[
        { ...claim, status: 'ACCEPTED', coveredCents: 6050 },
        { ...claim, id: 'c2', status: 'DENIED', reason: 'Not insured' },
      ]}
      currency="EUR"
      zone="UTC"
    />,
  );

  expect(screen.getByText('They pay €60.50')).toBeInTheDocument();
  expect(screen.getByText('They pay nothing')).toBeInTheDocument();
  expect(screen.getByText('They say: Not insured')).toBeInTheDocument();
  expect(screen.queryByRole('button')).not.toBeInTheDocument();
});

it('says since when an insurer thinks about it, and leaves room for another claim', () => {
  render(
    <Claims claims={[claim]} currency="EUR" zone="UTC">
      <SubmitClaim id="i1" />
    </Claims>,
  );

  expect(screen.getByRole('region', { name: 'What does the insurance say?' })).toHaveTextContent('Example Care');
  expect(screen.getByText(/Sent on Wednesday,? 23 December. Waiting for their answer/)).toBeInTheDocument();
  expect(screen.getByText('Member number M-1')).toBeInTheDocument();
  expect(screen.getByText('Ask an insurer to pay')).toBeInTheDocument();
});
