// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { PatientSummary } from '@/lib/practice';
import { render, screen } from '../../../test/react';
import { searchPatients } from './patient-search-action';
import { handOut, type OpenPrescription, openPrescriptions } from './pharmacy-actions';
import { PharmacyCounter } from './pharmacy-counter';

vi.mock('./patient-search-action', () => ({ searchPatients: vi.fn() }));
vi.mock('./pharmacy-actions', () => ({ handOut: vi.fn(), openPrescriptions: vi.fn() }));

const PAT: PatientSummary = {
  id: 'x1',
  mrn: 'MRN-1',
  fullName: 'Pat Jones',
  birthDate: '1980-02-01',
  gender: 'FEMALE',
  status: 'ACTIVE',
};

const prescription = (over: Partial<OpenPrescription> = {}) =>
  ({
    id: 'r1',
    version: 4,
    display: 'lisinopril 10 MG Oral Tablet',
    dosage: '1 tablet each morning',
    quantity: 30,
    daysSupply: 30,
    refillsLeft: 2,
    timesDispensed: 0,
    overrideReason: null,
    issuedAt: '2026-12-22T10:00:00Z',
    practitionerName: 'Dr Lena Moreau',
    ...over,
  }) as OpenPrescription;

const problem = (status: number, detail: string) => ({ status, detail, correlationId: null });

async function openPat() {
  render(<PharmacyCounter zone="UTC" />);
  await userEvent.type(screen.getByLabelText('Last name'), 'Jones');
  await userEvent.click(screen.getByRole('button', { name: 'Search' }));
  await userEvent.click(await screen.findByRole('button', { name: /prescriptions of Pat Jones. Born 1 Feb 1980/ }));
  await screen.findByRole('heading', { name: 'Pat Jones' });
}

const handOutButton = () => screen.getByRole('button', { name: 'Hand out lisinopril 10 MG Oral Tablet' });

beforeEach(() => {
  vi.mocked(handOut).mockReset().mockResolvedValue(null);
  vi.mocked(openPrescriptions).mockReset().mockResolvedValue({ ok: true, data: [prescription()] });
  vi.mocked(searchPatients).mockReset().mockResolvedValue({ ok: true, data: { patients: [PAT], total: 1, today: '2026-12-24' }, asked: 'Jones' });
});

describe('at the counter of the pharmacy', () => {
  it('a prescription is handed out, and the list is loaded again', async () => {
    await openPat();
    expect(screen.getByText(/Ask for the date of birth/)).toBeInTheDocument();
    expect(screen.getByRole('listitem')).toHaveTextContent('Give 30, enough for 30 days. 1 tablet each morning');
    expect(screen.getByText(/The first time/)).toHaveTextContent(/^From Dr Lena Moreau, .*22 December/);
    vi.mocked(openPrescriptions).mockResolvedValue({ ok: true, data: [] });

    await userEvent.click(handOutButton());

    expect(await screen.findByText('Nothing is ready for this patient.')).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Handed out: lisinopril 10 MG Oral Tablet');
    expect(vi.mocked(handOut).mock.calls[0]?.slice(0, 2)).toEqual(['r1', 4]);
  });

  it('a second try after a lost answer has the same key, so it can’t hand out twice', async () => {
    vi.mocked(handOut).mockResolvedValueOnce(problem(503, 'Please try again in a moment'));
    await openPat();

    await userEvent.click(handOutButton());
    expect(await screen.findByRole('alert')).toHaveTextContent('Please try again in a moment');
    await userEvent.click(handOutButton());

    const keys = vi.mocked(handOut).mock.calls.map(([, , key]) => key);
    expect(keys).toHaveLength(2);
    expect(keys[0]).toMatch(/^[0-9a-f-]{36}$/);
    expect(keys[1]).toBe(keys[0]);
  });

  it('a prescription that changed meanwhile has to be looked at again', async () => {
    vi.mocked(handOut).mockResolvedValueOnce(problem(409, 'The prescription changed'));
    await openPat();

    await userEvent.click(handOutButton());
    expect(await screen.findByRole('alert')).toHaveTextContent('The prescription changed');
    expect(screen.queryByRole('button', { name: /^Hand out/ })).not.toBeInTheDocument();

    vi.mocked(openPrescriptions).mockResolvedValue({
      ok: true,
      data: [prescription({ version: 5, timesDispensed: 1, refillsLeft: 1 })],
    });
    await userEvent.click(screen.getByRole('button', { name: 'Load it again' }));

    expect(await screen.findByText(/Handed out once before/)).toBeInTheDocument();
    expect(screen.getByText('1 refill left')).toBeInTheDocument();
    expect(handOutButton()).toBeInTheDocument();
  });

  it('a prescription that was written against a warning says so', async () => {
    const data = [prescription({ overrideReason: 'Nothing else helped' })];
    vi.mocked(openPrescriptions).mockResolvedValue({ ok: true, data });
    await openPat();

    expect(screen.getByText(/must not be taken with another drug/)).toHaveTextContent('Nothing else helped');
  });

  it('the next patient starts with an empty search', async () => {
    await openPat();
    await userEvent.click(screen.getByRole('button', { name: 'Somebody else' }));

    expect(screen.getByLabelText('Last name')).toHaveValue('');
    expect(screen.queryByText('Pat Jones')).not.toBeInTheDocument();
  });
});
