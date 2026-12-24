// @vitest-environment jsdom
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { searchPatients } from '@/app/(signed-in)/patient-search-action';
import { PatientSearch } from '@/app/(signed-in)/patient-search';
import type { Listed } from '@/lib/appointments';
import { clinicTimes } from '@/lib/times';
import { AppointmentSlip } from './appointment-slip';
import { Navigation } from './navigation';
import { NotLinked } from './not-linked';
import { Pager } from './pager';
import { ProblemNote } from './problem-note';
import { SettingsTabs } from './tabs';

vi.mock('@/app/(signed-in)/patient-search-action', () => ({ searchPatients: vi.fn() }));
const path = vi.hoisted(() => ({ current: '/' }));
vi.mock('next/navigation', () => ({ usePathname: () => path.current }));

describe('a problem', () => {
  it("shows the service's words and the reference", () => {
    render(<ProblemNote problem={{ status: 409, detail: 'Already cancelled', correlationId: 'abc-1' }} />);

    expect(screen.getByRole('alert')).toHaveTextContent('Already cancelled');
    expect(screen.getByRole('alert')).toHaveTextContent('abc-1');
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });

  it('offers the login again when that has ended', () => {
    render(<ProblemNote problem={{ status: 401, detail: 'Your login has ended.', correlationId: null }} />);

    expect(screen.getByRole('link', { name: 'Log in again' })).toHaveAttribute('href', '/login');
    expect(screen.queryByText(/Reference/)).not.toBeInTheDocument();
  });
});

describe('the menu', () => {
  it('has the pages of the role, and marks the open one', () => {
    path.current = '/appointments/7/move';
    render(<Navigation roles={['PATIENT']} />);

    const links = within(screen.getByRole('navigation')).getAllByRole('link');
    expect(links.map((link) => link.textContent)).toEqual([
      'Home',
      'Book',
      'Appointments',
      'Record',
      'Lab results',
      'Prescriptions',
      'Documents',
      'Chat',
      'Invoices',
      'Settings',
    ]);
    expect(links.filter((link) => link.ariaCurrent === 'page' || link.getAttribute('aria-current') === 'page'))
      .toHaveLength(1);
    expect(screen.getByRole('link', { name: 'Appointments' })).toHaveAttribute('aria-current', 'page');
  });

  it('shows a practitioner no patient pages', () => {
    path.current = '/today';
    render(<Navigation roles={['PRACTITIONER']} />);

    expect(screen.getAllByRole('link').map((link) => link.textContent)).toEqual(['Today', 'Patients', 'Chat']);
    expect(screen.getByRole('link', { name: 'Today' })).toHaveAttribute('aria-current', 'page');
  });

  it('leads somebody who works here and is a patient too to both, each page once', () => {
    path.current = '/today';
    render(<Navigation roles={['PATIENT', 'PRACTITIONER']} />);

    expect(screen.getByRole('link', { name: 'Home' })).toHaveAttribute('href', '/home');
    expect(screen.getByRole('link', { name: 'Today' })).toHaveAttribute('href', '/today');
    expect(screen.getByRole('link', { name: 'Today' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getAllByRole('link', { name: 'Chat' })).toHaveLength(1);
  });
});

describe('the menu on a phone', () => {
  it('opens with a button, and closes when a page was chosen', async () => {
    path.current = '/privacy';
    render(<Navigation roles={['PATIENT']} />);
    const menu = screen.getByRole('button', { name: 'Menu' });
    expect(menu).toHaveAttribute('aria-expanded', 'false');
    expect(screen.getByRole('link', { name: 'Settings' })).toHaveAttribute('aria-current', 'page');

    await userEvent.click(menu);
    expect(menu).toHaveAttribute('aria-expanded', 'true');

    await userEvent.click(screen.getByRole('link', { name: 'Documents' }));
    expect(menu).toHaveAttribute('aria-expanded', 'false');
  });
});

describe('tabs', () => {
  it('mark the open page', () => {
    render(<SettingsTabs current="/privacy" />);

    const tabs = within(screen.getByRole('navigation', { name: 'Settings' })).getAllByRole('link');
    expect(tabs.map((tab) => [tab.textContent, tab.getAttribute('aria-current')])).toEqual([
      ['Messages', null],
      ['Privacy', 'page'],
    ]);
  });
});

describe('a login that stands for no patient', () => {
  it('is told what to do about it, or that the page is not theirs', () => {
    const { rerender } = render(<NotLinked roles={['PATIENT']} />);
    expect(screen.getByRole('heading')).toHaveTextContent('Your login is not connected yet');

    rerender(<NotLinked roles={['PRACTITIONER']} />);
    expect(screen.getByRole('heading')).toHaveTextContent('This page is for patients');
  });
});

describe('the way through a long list', () => {
  const hrefFor = (number: number) => `/x?page=${number}`;

  it('leads both ways from the middle', () => {
    render(<Pager page={1} totalPages={3} hrefFor={hrefFor} />);

    expect(screen.getByText('Page 2 of 3')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Newer' })).toHaveAttribute('href', '/x?page=1');
    expect(screen.getByRole('link', { name: 'Older' })).toHaveAttribute('href', '/x?page=3');
  });

  it('has no dead ends', () => {
    const { rerender, container } = render(<Pager page={0} totalPages={2} hrefFor={hrefFor} />);
    expect(screen.queryByRole('link', { name: 'Newer' })).not.toBeInTheDocument();
    rerender(<Pager page={1} totalPages={2} hrefFor={hrefFor} />);
    expect(screen.queryByRole('link', { name: 'Older' })).not.toBeInTheDocument();
    rerender(<Pager page={0} totalPages={1} hrefFor={hrefFor} />);
    expect(container).toBeEmptyDOMElement();
  });
});

describe('an appointment', () => {
  const appointment: Listed = {
    id: 'a1',
    practitionerId: 'p1',
    patientId: 'x1',
    slotStart: '2026-12-24T08:00:00Z',
    slotEnd: '2026-12-24T08:30:00Z',
    status: 'REQUESTED',
    reason: null,
    cancelReason: null,
    createdAt: '2026-12-01T08:00:00Z',
    updatedAt: '2026-12-01T08:00:00Z',
    version: 0,
    practitionerName: null,
  };
  const times = clinicTimes('Europe/Paris', new Date('2026-12-23T12:00:00Z'));

  it("is shown on the clinic's clock, also when the name can't be looked up", () => {
    render(<AppointmentSlip appointment={appointment} times={times} />);

    const slip = screen.getByRole('article');
    expect(slip).toHaveTextContent('9:00until 9:30');
    expect(slip).toHaveTextContent('Thursday 24 December');
    expect(slip).toHaveTextContent('The name can’t be shown right now');
    expect(slip).toHaveTextContent('Waiting for the clinic to confirm');
  });

  it('says why the patient wanted to come and why it was cancelled', () => {
    const cancelled: Listed = {
      ...appointment,
      status: 'CANCELLED',
      reason: 'Travel vaccination',
      cancelReason: 'The trip is off',
    };
    render(<AppointmentSlip appointment={cancelled} times={times} />);

    const slip = screen.getByRole('article');
    expect(slip).toHaveTextContent('Travel vaccination');
    expect(slip).toHaveTextContent('Cancelled: The trip is off');
  });
});

describe('finding a patient', () => {
  const patient = {
    id: 'x1',
    mrn: 'HP-000001',
    fullName: 'Iris Novak',
    birthDate: '1980-02-03',
    gender: 'FEMALE' as const,
    status: 'DECEASED' as const,
  };

  async function searchFor(name: string) {
    render(<PatientSearch />);
    await userEvent.type(screen.getByRole('searchbox', { name: 'Last name' }), name);
    await userEvent.click(screen.getByRole('button', { name: 'Search' }));
  }

  it('lists who was found, says who is not active, and that there are more', async () => {
    vi.mocked(searchPatients).mockResolvedValue({ ok: true, data: { patients: [patient], total: 31 } });

    await searchFor('Nov');

    expect(await screen.findByRole('listitem')).toHaveTextContent('Iris Novakborn 1980-02-03, record HP-000001, deceased');
    expect(screen.getByText(/Showing 1 of 31/)).toBeInTheDocument();
    expect(vi.mocked(searchPatients).mock.calls[0]?.[1].get('lastName')).toBe('Nov');
  });

  it('says so when there is nobody, and when it went wrong', async () => {
    vi.mocked(searchPatients).mockResolvedValueOnce({ ok: true, data: { patients: [], total: 0 } });
    await searchFor('Xyz');
    expect(await screen.findByText('Nobody with that last name.')).toBeInTheDocument();

    vi.mocked(searchPatients).mockResolvedValueOnce({
      ok: false,
      problem: { status: 503, detail: 'Please try again', correlationId: null },
    });
    await userEvent.type(screen.getByRole('searchbox'), 'Xyz');
    await userEvent.click(screen.getByRole('button', { name: 'Search' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Please try again');
  });
});
