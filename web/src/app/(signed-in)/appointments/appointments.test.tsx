// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import OneAppointment from './[id]/page';
import Appointments from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const booked = (id: string, slotStart: string, status: string, over: object = {}) => ({
  id,
  patientId: 'x1',
  practitionerId: 'p1',
  slotStart,
  slotEnd: slotStart.replace('09:00', '09:30'),
  status,
  reason: 'Check-up',
  cancelReason: null,
  ...over,
});
const LATER = booked('later', '2099-03-02T09:00:00Z', 'REQUESTED');
const NEXT = booked('next', '2099-01-05T09:00:00Z', 'CONFIRMED');
const OFF = booked('off', '2099-01-04T09:00:00Z', 'CANCELLED', { cancelReason: 'The doctor is ill' });
const OVER = booked('over', '2020-01-06T09:00:00Z', 'COMPLETED');

async function open(routes: Parameters<typeof gatewayWith>[0]) {
  gateway = await gatewayWith({
    'GET /api/v1/identity/me': me(),
    'GET /api/v1/practitioners/p1': { body: { id: 'p1', fullName: 'Dr. Jamie Doe' } },
    ...routes,
  });
}
afterEach(() => gateway.server.close());

describe('the appointments', () => {
  const show = () => renderPage(Appointments({ params: Promise.resolve({}), searchParams: Promise.resolve({}) }));

  it('begin with the next one, and keep those that are over or cancelled below', async () => {
    await open({ 'GET /api/v1/appointments': pageOf([LATER, NEXT, OFF, OVER]) });
    await show();

    const looks = screen.getAllByRole('link', { name: 'Look at it' });
    expect(looks.map((one) => one.getAttribute('href'))).toEqual(['/appointments/next', '/appointments/later']);
    const past = within(screen.getByRole('region', { name: 'Past and cancelled' }));
    expect(past.getAllByRole('listitem').map((one) => one.textContent)).toEqual([
      expect.stringContaining('The doctor is ill'),
      expect.stringContaining('Done'),
    ]);
    expect(past.queryByRole('link')).not.toBeInTheDocument();
  });

  it('lead to a first one when there are none', async () => {
    await open({ 'GET /api/v1/appointments': pageOf([]) });
    await show();

    expect(screen.getByRole('link', { name: 'Book your first one' })).toHaveAttribute('href', '/book');
    expect(screen.queryByRole('region')).not.toBeInTheDocument();
  });
});

describe('one appointment', () => {
  const show = (id: string, query: Record<string, string> = {}) =>
    renderPage(OneAppointment({ params: Promise.resolve({ id }), searchParams: Promise.resolve(query) }));

  it('can be moved and cancelled while it is still to come', async () => {
    await open({ 'GET /api/v1/appointments/next': { body: NEXT } });
    await show('next');

    expect(screen.getByRole('link', { name: 'Move to another time' })).toHaveAttribute('href', '/appointments/next/move');
    expect(screen.getByRole('button', { name: 'Cancel the appointment' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Get the confirmation' })).toHaveAttribute('href', '/documents');
  });

  it('offers nothing that isn’t possible any more once it was cancelled', async () => {
    await open({ 'GET /api/v1/appointments/off': { body: OFF } });
    await show('off', { cancelled: '' });

    expect(screen.getByRole('heading', { level: 1, name: 'Your appointment is cancelled' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Move to another time' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Get the confirmation' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('has no confirmation before the clinic confirmed it', async () => {
    await open({ 'GET /api/v1/appointments/later': { body: LATER } });
    await show('later', { new: '' });

    expect(screen.getByRole('heading', { level: 1, name: 'Your appointment is booked' })).toBeInTheDocument();
    expect(screen.getByText('Waiting for the clinic to confirm')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Get the confirmation' })).not.toBeInTheDocument();
  });
});
