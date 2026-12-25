import { describe, expect, it } from 'vitest';
import { type Change, changed, conversation, type Conversation, type Message, type RoomFrame, type Side } from './conversation';

const message = (number: number, sender: Side = 'PRACTITIONER', over: Partial<Message> = {}): Message => ({
  id: `m${number}`,
  sender,
  body: `text ${number}`,
  sentAt: new Date(1_800_000_000_000 + number * 1000).toISOString(),
  clientId: null,
  read: false,
  citations: [],
  ...over,
});
const after = (start: Conversation, ...changes: Change[]) => changes.reduce(changed, start);
const frame = (one: RoomFrame): Change => ({ type: 'frame', frame: one });
const page = (messages: Message[], more = false, older = false): Change => ({ type: 'history', messages, more, older });
const start = conversation('PATIENT', false, false);
const ids = ({ messages }: Conversation) => messages.map(({ id }) => id);

describe('the messages', () => {
  it('are in order, however they arrive, and each is there once', () => {
    const now = after(
      start,
      frame({ kind: 'message', message: message(4) }),
      page([message(4), message(3), message(2)], true),
      page([message(1)], false, true),
    );

    expect(ids(now)).toEqual(['m1', 'm2', 'm3', 'm4']);
    expect(now.more).toBe(false);
  });

  it('stay when the connection comes back and brings the last page again', () => {
    const now = after(start, page([message(3), message(2)], true), page([message(1)], false, true), page([message(4), message(3)], true));

    expect(ids(now)).toEqual(['m1', 'm2', 'm3', 'm4']);
    // All older ones were loaded before
    expect(now.more).toBe(false);
  });

  it('have no hidden gap after a long pause: the old ones go, and can be loaded again', () => {
    const now = after(start, page([message(2), message(1)]), frame({ kind: 'message', message: message(60) }), page([message(59), message(58)], true));
    expect(ids(now)).toEqual(['m58', 'm59', 'm60']);
    expect(now.more).toBe(true);
  });

  it('are read up to the one that the other side names', () => {
    const now = after(
      start,
      page([message(4, 'PATIENT'), message(3), message(2, 'PATIENT'), message(1, 'PATIENT')]),
      frame({ kind: 'read', side: 'PRACTITIONER', messageId: 'm3' }),
      frame({ kind: 'read', side: 'PATIENT', messageId: 'm4' }),
      frame({ kind: 'read', side: 'PRACTITIONER', messageId: 'unknown' }),
    );

    expect(now.messages.map(({ read }) => read)).toEqual([true, true, false, false]);
  });
});

describe('what I write', () => {
  const written: Change = { type: 'written', clientId: 'c1', body: 'Hello' };

  it('is on its way until it is in the room', () => {
    expect(after(start, written).drafts).toEqual([{ clientId: 'c1', body: 'Hello', refused: null }]);
    expect(after(start, written, frame({ kind: 'message', message: message(1, 'PATIENT', { clientId: 'c1' }) })).drafts).toEqual([]);
    // Or in the history, when the frame was lost
    expect(after(start, written, page([message(1, 'PATIENT', { clientId: 'c1' })])).drafts).toEqual([]);
  });

  it('can be refused, and sent again', () => {
    const problem = { status: 429, detail: 'Too fast', correlationId: null };
    const refused = after(start, written, { type: 'refused', clientId: 'c1', problem });
    expect(refused.drafts[0]?.refused).toEqual(problem);
    expect(after(refused, { type: 'again', clientId: 'c1' }).drafts[0]?.refused).toBeNull();
    expect(after(start, { type: 'refused', clientId: 'other', problem })).toEqual(start);
  });
});

describe('the other one', () => {
  it('comes, types, writes and leaves', () => {
    const typing = after(start, frame({ kind: 'presence', side: 'PRACTITIONER', online: true }), frame({ kind: 'typing', side: 'PRACTITIONER' }));
    expect(typing).toMatchObject({ online: true, typing: 1 });
    expect(after(typing, frame({ kind: 'message', message: message(1) })).typing).toBe(0);
    expect(after(typing, { type: 'typing-over' }).typing).toBe(0);
    expect(after(typing, frame({ kind: 'presence', side: 'PRACTITIONER', online: false }))).toMatchObject({ online: false, typing: 0 });
  });

  it('is never me on another device', () => {
    expect(after(start, frame({ kind: 'presence', side: 'PATIENT', online: true }), frame({ kind: 'typing', side: 'PATIENT' }))).toEqual(start);
  });
});

describe('an answer of the assistant', () => {
  const piece = (part: number, text: string) => frame({ kind: 'answer', messageId: 'm1', part, text });

  it('grows, and is then replaced by the message', () => {
    const half = after(start, piece(0, 'Your potassium'), piece(1, ' was 4.1.'));
    expect(half.answer).toEqual({ text: 'Your potassium was 4.1.', parts: 2 });
    expect(after(half, frame({ kind: 'message', message: message(2, 'ASSISTANT') }))).toMatchObject({ answer: null, messages: [{ id: 'm2' }] });
  });

  it('shows no text with a hole in it', () => {
    expect(after(start, piece(0, 'You should'), piece(2, 'take it')).answer).toEqual({ text: null, parts: 3 });
    expect(after(conversation('PATIENT', null, true), piece(5, 'late'), piece(6, 'r')).answer).toEqual({ text: null, parts: 7 });
  });

  it('can fail, until the next question', () => {
    const failed = after(start, piece(0, 'You'), frame({ kind: 'answer-failed', messageId: 'm1', reason: 'unavailable' }));
    expect(failed).toMatchObject({ answer: null, failed: 'unavailable' });
    expect(after(failed, { type: 'written', clientId: 'c2', body: 'Again?' }).failed).toBeNull();
  });
});
