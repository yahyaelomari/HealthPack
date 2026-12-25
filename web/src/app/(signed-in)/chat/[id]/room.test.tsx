// @vitest-environment jsdom
import { render as renderBare } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Message, RoomFrame } from '@/lib/conversation';
import { goLive, type LiveState } from '@/lib/live';
import arabicProblems from '@/words/ar/problems.json';
import problems from '@/words/en/problems.json';
import { Speaker } from '@/words/speaker';
import { act, render, screen, within } from '../../../../../test/react';
import { history, isHere, send } from '../actions';
import { Room, type RoomProps } from './room';

vi.mock('../actions', () => ({ history: vi.fn(), isHere: vi.fn(), send: vi.fn(), ticket: vi.fn() }));
vi.mock('@/lib/live', () => ({ goLive: vi.fn() }));

const message = (id: string, sender: Message['sender'], body: string, over: Partial<Message> = {}): Message => ({
  id,
  sender,
  body,
  sentAt: '2026-12-01T10:00:00Z',
  clientId: null,
  read: false,
  citations: [],
  ...over,
});
/** What the page sent over the live connection, and how a test plays the other end of it. */
const sent = vi.fn();
let connected = true;
let wishes: Parameters<typeof goLive>[0];
const state = (now: LiveState) => act(async () => wishes.onState(now));
const arrives = (frame: RoomFrame) => act(async () => wishes.listen['/topic/rooms.r1']?.(frame));
const goesWrong = (body: object) => act(async () => wishes.listen['/user/queue/errors']?.(body));

beforeEach(() => {
  connected = true;
  sent.mockReset();
  vi.mocked(send).mockReset();
  vi.mocked(history)
    .mockReset()
    .mockResolvedValue({ ok: true, data: { messages: [message('m1', 'PRACTITIONER', 'Hello Pat')], more: false } });
  vi.mocked(isHere).mockReset().mockResolvedValue(true);
  vi.mocked(goLive).mockImplementation((given) => {
    wishes = given;
    return { send: (...what) => connected && (sent(...what), true), close: vi.fn() };
  });
});

const PROPS: RoomProps = {
  id: 'r1',
  mine: 'PATIENT',
  name: 'Dr Moreau',
  tone: 'emerald',
  closed: false,
  online: true,
  answering: false,
  assistant: false,
  address: 'ws://x',
  timeZone: 'UTC',
};
async function open(over: Partial<RoomProps> = {}) {
  render(<Room {...PROPS} {...over} />);
  await state('live');
  return screen.getByRole('log');
}
const write = (text: string, field = 'Your message') => userEvent.type(screen.getByLabelText(field), text);

describe('a conversation', () => {
  it('loads the history again once nothing can be missed, and says what was read', async () => {
    const log = await open();

    expect(within(log).getByText('Hello Pat')).toBeTruthy();
    expect(history).toHaveBeenCalledTimes(2);
    expect(screen.getByRole('status').textContent).toBe('Is here');
    expect(sent).toHaveBeenCalledWith('/app/rooms.r1.read', { messageId: 'm1' });
  });

  it('finds out about somebody who came before it was listening', async () => {
    render(<Room {...PROPS} online={false} />);
    expect(isHere).not.toHaveBeenCalled();

    await state('live');

    expect(screen.getByRole('status').textContent).toBe('Is here');
  });

  it('believes the news about who is here more than an answer that was asked for before', async () => {
    let answer: (online: boolean) => void = () => {};
    vi.mocked(isHere).mockReturnValue(new Promise((done) => (answer = done)));
    await open({ online: false });

    await arrives({ kind: 'presence', side: 'PRACTITIONER', online: true });
    await act(async () => answer(false));

    expect(screen.getByRole('status').textContent).toBe('Is here');
  });

  it('sends with Enter, shows the message at once, and as text when it holds HTML', async () => {
    const log = await open();
    await write('<b>Hi</b>{Enter}');

    expect(within(log).getByText('<b>Hi</b>')).toBeTruthy();
    expect(within(log).getByText('On its way')).toBeTruthy();
    const [, body] = sent.mock.calls.find(([destination]) => destination === '/app/rooms.r1.message') ?? [];
    expect(body).toMatchObject({ body: '<b>Hi</b>' });

    await arrives({ kind: 'message', message: message('m2', 'PATIENT', '<b>Hi</b>', { clientId: body.clientId }) });
    expect(within(log).getAllByText('<b>Hi</b>')).toHaveLength(1);
    expect(within(log).queryByText('On its way')).toBeNull();
  });

  it('sends over REST without a live connection, and keeps a refused message with its reason', async () => {
    const problem = { status: 409, detail: 'This chat is closed', original: 'Room is shut', correlationId: null };
    vi.mocked(send).mockResolvedValue({ ok: false, problem });
    const log = await open();
    connected = false;
    await state('connecting');
    await write('Hi{Enter}');

    expect(await within(log).findByText(/Not sent: This chat is closed/)).toBeTruthy();
    expect(within(log).getByText('Room is shut').lang).toBe('en');
    const [, , clientId] = vi.mocked(send).mock.calls[0] ?? [];
    await userEvent.click(within(log).getByRole('button', { name: 'Try again' }));
    // The same ID, so it can't be there twice
    expect(vi.mocked(send).mock.calls[1]?.[2]).toBe(clientId);
  });

  it('sends what was on its way again after the connection was lost', async () => {
    await open();
    await write('Hi{Enter}');
    sent.mockClear();
    await state('connecting');
    await state('live');

    expect(sent).toHaveBeenCalledWith('/app/rooms.r1.message', expect.objectContaining({ body: 'Hi' }));
  });

  it('shows an error at the message it is about', async () => {
    const log = await open();
    await write('Hi{Enter}');
    const [, { clientId }] = sent.mock.calls.find(([destination]) => destination === '/app/rooms.r1.message') ?? [];
    await goesWrong({ status: 429, detail: 'Too fast', clientId });
    expect(within(log).getByText(/Not sent: Too fast/)).toBeTruthy();

    await goesWrong({ status: 400, detail: 'Impossible', clientId: null });
    expect(screen.getByRole('alert').textContent).toContain('Impossible');
  });

  it('says in plain words what a service refused in its own', async () => {
    await open();
    const own = 'This chat is closed and takes no more messages';
    await goesWrong({ status: 409, detail: own, clientId: null });

    expect(screen.getByRole('alert').textContent).toContain(problems.chatClosed);
  });

  it('shows who is typing, and until their message is here', async () => {
    const log = await open();
    await arrives({ kind: 'typing', side: 'PRACTITIONER' });
    expect(within(log).getByText('Dr Moreau is typing…')).toBeTruthy();

    await arrives({ kind: 'message', message: message('m2', 'PRACTITIONER', 'Take it with food') });
    expect(within(log).queryByText('Dr Moreau is typing…')).toBeNull();
  });

  it('says which of the own messages were read', async () => {
    const log = await open();
    await arrives({ kind: 'message', message: message('m2', 'PATIENT', 'Hello') });
    expect(within(log).queryByText(/, read$/)).toBeNull();

    await arrives({ kind: 'read', side: 'PRACTITIONER', messageId: 'm2' });
    expect(within(log).getByText(/, read$/)).toBeTruthy();
  });

  it('speaks Arabic around messages that keep their own direction', async () => {
    renderBare(
      <Speaker language="ar">
        <Room {...PROPS} />
      </Speaker>,
    );
    await state('live');
    const log = screen.getByRole('log');
    expect(within(log).getByText('Hello Pat').getAttribute('dir')).toBe('auto');

    await arrives({ kind: 'typing', side: 'PRACTITIONER' });
    expect(within(log).getByText('Dr Moreau: جارٍ الكتابة…')).toBeTruthy();

    await goesWrong({ status: 400, detail: 'Impossible', clientId: null });
    const alert = screen.getByRole('alert');
    expect(alert.textContent).toContain(arabicProblems.notAccepted);
    expect(within(alert).getByText('Impossible').getAttribute('lang')).toBe('en');
  });

  it('takes no more messages once it was ended', async () => {
    await open({ closed: true });
    expect(screen.queryByLabelText('Your message')).toBeNull();
    expect(screen.getByText(/Your practitioner can open it again/)).toBeTruthy();
  });

  it('asks to log in again when the login has ended', async () => {
    await open();
    await state('logged-out');
    expect(screen.getByRole('status').textContent).toContain('Your login has ended');
  });
});

describe('the assistant', () => {
  const room = { name: 'AI assistant', online: null, assistant: true } as const;

  it('shows its answer while it grows, then with its sources, and takes one question at a time', async () => {
    const log = await open(room);
    await arrives({ kind: 'answer', messageId: 'q1', part: 0, text: 'Your sodium' });
    expect(within(log).getByText('Your sodium')).toBeTruthy();
    await write('More', 'Your question');
    expect(screen.getByRole('button', { name: 'Send' })).toHaveProperty('disabled', true);

    const citations = [{ documentId: 'd1', page: 2, quote: 'Sodium 141' }];
    await arrives({ kind: 'message', message: message('m2', 'ASSISTANT', 'Your sodium is normal.', { citations }) });
    expect(within(log).queryByText('Your sodium')).toBeNull();
    expect(within(log).getByRole('link').getAttribute('href')).toBe('/documents/d1/file');
    expect(screen.getByRole('button', { name: 'Send' })).toHaveProperty('disabled', false);
  });

  it('says what to do when it may not answer', async () => {
    await open(room);
    await arrives({ kind: 'answer-failed', messageId: 'q1', reason: 'consent-needed' });
    expect(within(screen.getByRole('alert')).getByRole('link').getAttribute('href')).toBe('/privacy');
  });

  it('takes shorter texts than a practitioner', async () => {
    await open(room);
    expect(screen.getByLabelText('Your question').getAttribute('maxlength')).toBe('2000');
  });
});
