// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { EMPTY } from '@/lib/patient-form';
import type { PatientSummary } from '@/lib/practice';
import { render, screen, within } from '../../../../test/react';
import { register } from './actions';
import { NewPatientForm } from './patient-form';

vi.mock('./actions', () => ({ register: vi.fn(), change: vi.fn() }));

it('shows who it may be before a second record is made, and keeps what was typed', async () => {
  const twin = { id: 'x1', fullName: 'Pat Jones', mrn: 'P-1', birthDate: '1984-05-17' } as PatientSummary;
  vi.mocked(register).mockResolvedValue({ values: { ...EMPTY, firstName: 'Pat' }, alike: [twin], asked: 'a' });
  render(<NewPatientForm />);

  await userEvent.type(screen.getByLabelText('First name'), 'Pat');
  await userEvent.type(screen.getByLabelText('Last name'), 'Jones');
  await userEvent.type(screen.getByLabelText('Birth date'), '1984-05-17');
  await userEvent.click(screen.getByRole('button', { name: 'Register' }));

  const question = await screen.findByRole('alert');
  expect(question).toHaveTextContent('They have the same last name and birth date.');
  expect(question).toHaveTextContent('Born 17 May 1984. Record P-1');
  expect(within(question).getByRole('link', { name: 'Yes, open this one: Pat Jones, record P-1' })).toHaveAttribute(
    'href',
    '/patients/x1',
  );
  expect(screen.getByRole('button', { name: 'No, it is someone else: register' })).toBeEnabled();
  expect(screen.getByLabelText('First name')).toHaveValue('Pat');
});
