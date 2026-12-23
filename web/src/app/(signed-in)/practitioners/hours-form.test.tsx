// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { saveHours } from './actions';
import { HoursForm } from './hours-form';

vi.mock('./actions', () => ({ saveHours: vi.fn() }));
beforeEach(() => vi.mocked(saveHours).mockReset().mockResolvedValue(null));

const MONDAY = { day: 'MONDAY' as const, from: '09:00:00', to: '12:00:00', slotMinutes: 20 };
const press = (name: string | RegExp) => userEvent.click(screen.getByRole('button', { name }));

describe('working hours', () => {
  it('are saved as a whole week, and the next day is suggested with the same hours', async () => {
    render(<HoursForm id="p1" hours={[MONDAY]} />);

    await press('Add hours');
    await userEvent.selectOptions(screen.getAllByLabelText('Day')[1] as HTMLElement, 'Friday');
    await press('Save the week');

    expect(saveHours).toHaveBeenCalledWith('p1', [
      { day: 'MONDAY', from: '09:00', to: '12:00', slotMinutes: 20 },
      { day: 'FRIDAY', from: '09:00', to: '12:00', slotMinutes: 20 },
    ]);
    expect(await screen.findByText('Saved')).toBeTruthy();
    // What was chosen is still there
    expect(screen.getAllByLabelText<HTMLSelectElement>('Day').map(({ value }) => value)).toEqual(['MONDAY', 'FRIDAY']);
  });

  it('can be removed until none are left', async () => {
    render(<HoursForm id="p1" hours={[MONDAY]} />);

    await press('Remove Monday, 09:00 until 12:00');
    expect(screen.getByText('None yet, so nobody can book an appointment.')).toBeTruthy();
    await press('Save the week');

    expect(saveHours).toHaveBeenCalledWith('p1', []);
  });

  it('say why the service refused, until something changes', async () => {
    vi.mocked(saveHours).mockResolvedValue({ status: 409, detail: 'These hours overlap', correlationId: null });
    render(<HoursForm id="p1" hours={[MONDAY]} />);

    await press('Save the week');
    expect((await screen.findByRole('alert')).textContent).toBe('These hours overlap');
    expect(screen.queryByText('Saved')).toBeNull();

    await press('Add hours');
    expect(screen.queryByRole('alert')).toBeNull();
  });
});
