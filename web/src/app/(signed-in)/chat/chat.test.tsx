// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Language } from '@/words/languages';
import { gatewayWith, me, pageOf, patientsNamed } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import NewChat from './new/page';
import Chat from './page';

const reader = vi.hoisted(() => ({ language: 'en' as Language }));
vi.mock('@/lib/language', () => ({ language: async () => reader.language }));
let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const PRACTITIONER = me({ roles: ['PRACTITIONER'], patientId: null, practitionerId: 'p1' });
const room = (id: string, over: object = {}) => ({
  id,
  type: 'CARE',
  patientId: 'x1',
  practitionerId: 'p1',
  status: 'OPEN',
  unread: 0,
  online: false,
  answering: false,
  lastActivityAt: '2026-12-01T09:00:00Z',
  ...over,
});
const assistant = room('r9', { type: 'ASSISTANT', practitionerId: null, online: null });

async function open(routes: Parameters<typeof gatewayWith>[0]) {
  gateway = await gatewayWith({
    'GET /api/v1/identity/me': me(),
    'GET /api/v1/practitioners/p1': { body: { id: 'p1', fullName: 'Dr. Jamie Doe' } },
    'POST /graphql': patientsNamed({ x1: 'Pat Jones' }),
    ...routes,
  });
}
const rooms = (...all: object[]) => ({ 'GET /api/v1/chat/rooms': pageOf(all) });

beforeEach(() => {
  reader.language = 'en';
});
afterEach(() => gateway.server.close());

describe('the conversations', () => {
  it('show who is there and what is new', async () => {
    await open(rooms(room('r1', { unread: 2, online: true }), room('r2', { status: 'CLOSED', online: true })));
    await renderPage(Chat());

    const [first, second] = screen.getAllByRole('link', { name: /Dr\. Jamie Doe/ });
    expect(first).toHaveAttribute('href', '/chat/r1');
    expect(first).toHaveTextContent(/2 new.*Here now/);
    expect(second).toHaveTextContent('Ended');
    expect(second).not.toHaveTextContent('Here now');
    expect(screen.getByText(/In an emergency, call/)).toBeInTheDocument();
  });

  it('offer the assistant until there is a conversation with it', async () => {
    await open(rooms());
    const { unmount } = await renderPage(Chat());
    expect(screen.getByText('No conversations yet.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ask the AI assistant' })).toBeInTheDocument();
    unmount();
    await gateway.server.close();

    await open(rooms(assistant));
    await renderPage(Chat());
    expect(screen.getByRole('link', { name: /AI assistant/ })).toHaveAttribute('href', '/chat/r9');
    expect(screen.queryByRole('button', { name: 'Ask the AI assistant' })).not.toBeInTheDocument();
  });

  it('show a practitioner the patients, and no assistant', async () => {
    await open({ ...rooms(room('r1')), 'GET /api/v1/identity/me': PRACTITIONER });
    await renderPage(Chat());

    expect(screen.getByRole('link', { name: /Pat Jones/ })).toHaveAttribute('href', '/chat/r1');
    expect(screen.getByRole('link', { name: 'Write to a patient' })).toHaveAttribute('href', '/chat/new');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('still say what to do in an emergency when they can’t be read', async () => {
    await open({ 'GET /api/v1/chat/rooms': { status: 503 } });
    await renderPage(Chat());

    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.getByText(/In an emergency, call/)).toBeInTheDocument();
  });

  it.each([
    [1, 'رسالة جديدة'],
    [2, 'رسالتان جديدتان'],
    [5, '5 رسائل جديدة'],
  ])('count %i new messages in Arabic', async (unread, words) => {
    reader.language = 'ar';
    await open(rooms(room('r1', { unread })));
    await renderPage(Chat());

    expect(within(screen.getByRole('link', { name: /Dr\. Jamie Doe/ })).getByText(words)).toBeInTheDocument();
  });
});

describe('a new conversation', () => {
  const appointment = (id: string) => ({ id, patientId: 'x1', practitionerId: 'p1', slotStart: '2026-12-01T09:00:00Z' });

  it('is offered to a patient once with each practitioner they know', async () => {
    await open({ 'GET /api/v1/appointments': pageOf([appointment('a1'), appointment('a2')]) });
    await renderPage(NewChat());

    expect(screen.getAllByRole('button').map((one) => one.getAttribute('aria-label'))).toEqual(['Write to Dr. Jamie Doe']);
    expect(screen.queryByRole('search')).not.toBeInTheDocument();
  });

  it('says how it becomes possible', async () => {
    await open({ 'GET /api/v1/appointments': pageOf([]) });
    await renderPage(NewChat());

    expect(screen.getByText(/Once you have an appointment/)).toBeInTheDocument();
  });

  it('begins with a search for a practitioner', async () => {
    await open({ 'GET /api/v1/identity/me': PRACTITIONER });
    await renderPage(NewChat());

    expect(screen.getByRole('search')).toBeInTheDocument();
    expect(screen.queryByText(/Practitioners you have an appointment with/)).not.toBeInTheDocument();
  });
});
