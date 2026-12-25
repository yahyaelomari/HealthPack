import type { components } from '@/api/chat';
import type { Problem } from './answer';

export type Message = components['schemas']['MessageResponse'];
export type Side = Message['sender'];
export type FailureReason = 'consent-needed' | 'limit-reached' | 'unavailable';

/** What arrives in a room over the live connection. docs/chat.md explains each kind. */
export type RoomFrame =
  | { kind: 'message'; message: Message }
  | { kind: 'read'; side: Side; messageId: string }
  | { kind: 'typing'; side: Side }
  | { kind: 'presence'; side: Side; online: boolean }
  | { kind: 'answer'; messageId: string; part: number; text: string }
  | { kind: 'answer-failed'; messageId: string; reason: FailureReason };

/** Written here, and not known to be saved yet. */
export interface Draft {
  clientId: string;
  body: string;
  /** Why the service refused it, or null while it is on its way. */
  refused: Problem | null;
}

export interface Conversation {
  mine: Side;
  /** The oldest first. */
  messages: Message[];
  /** Whether there are older ones. */
  more: boolean;
  drafts: Draft[];
  /** Null when nobody knows. */
  online: boolean | null;
  /** Counts what says that the other one is typing. 0 means they aren't. */
  typing: number;
  /** The assistant's answer while it is being written. `text` is null when its beginning was missed. */
  answer: { text: string | null; parts: number } | null;
  failed: FailureReason | null;
}

export type Change =
  | { type: 'history'; messages: Message[]; more: boolean; older: boolean }
  | { type: 'frame'; frame: RoomFrame }
  | { type: 'written'; clientId: string; body: string }
  | { type: 'again'; clientId: string }
  | { type: 'refused'; clientId: string; problem: Problem }
  | { type: 'here'; online: boolean | null }
  | { type: 'typing-over' };

export function conversation(mine: Side, online: boolean | null, answering: boolean): Conversation {
  return {
    mine,
    messages: [],
    more: false,
    drafts: [],
    online,
    typing: 0,
    answer: answering ? { text: null, parts: 0 } : null,
    failed: null,
  };
}

export function changed(now: Conversation, change: Change): Conversation {
  switch (change.type) {
    case 'history':
      return withHistory(now, change);
    case 'frame':
      return withFrame(now, change.frame);
    case 'written':
      return {
        ...now,
        failed: null,
        drafts: [...now.drafts, { clientId: change.clientId, body: change.body, refused: null }],
      };
    case 'again':
      return withDraft(now, change.clientId, null);
    case 'refused':
      return withDraft(now, change.clientId, change.problem);
    case 'here':
      return { ...now, online: change.online };
    case 'typing-over':
      return { ...now, typing: 0 };
  }
}

/** Pages come with the newest first, and may hold messages that are here already. */
function withHistory(now: Conversation, { messages, more, older }: Extract<Change, { type: 'history' }>): Conversation {
  const known = new Set(now.messages.map(({ id }) => id));
  const connected = older || now.messages.length === 0 || messages.some(({ id }) => known.has(id));
  if (!connected && more) {
    // After a long pause there is a gap between the two. The older ones can be loaded again
    const oldest = Math.min(...messages.map(({ sentAt }) => Date.parse(sentAt)));
    const live = now.messages.filter(({ sentAt }) => Date.parse(sentAt) > oldest);
    return { ...now, ...saved(now, merged(live, messages)), more };
  }
  // A page that ends at the very beginning says that nothing is older, whichever page it is
  const knows = older || !more || now.messages.length === 0;
  return { ...now, ...saved(now, merged(now.messages, messages)), more: knows ? more : now.more };
}

function withFrame(now: Conversation, frame: RoomFrame): Conversation {
  switch (frame.kind) {
    case 'message': {
      const { message } = frame;
      return {
        ...now,
        ...saved(now, merged(now.messages, [message])),
        typing: message.sender === now.mine ? now.typing : 0,
        // The question is in, so its answer begins; or the whole answer is here
        answer: message.sender === 'ASSISTANT' ? null : now.answer,
      };
    }
    case 'read':
      return frame.side === now.mine ? now : { ...now, messages: readUntil(now, frame.messageId) };
    case 'typing':
      return frame.side === now.mine ? now : { ...now, typing: now.typing + 1 };
    case 'presence':
      return frame.side === now.mine ? now : { ...now, online: frame.online, typing: frame.online ? now.typing : 0 };
    case 'answer':
      return { ...now, failed: null, answer: nextPiece(now.answer, frame) };
    case 'answer-failed':
      return { ...now, answer: null, failed: frame.reason };
  }
}

/** One that is missing leaves a hole in a sentence. Then the text waits for the complete answer. */
function nextPiece(answer: Conversation['answer'], { part, text }: { part: number; text: string }) {
  if (part === 0) {
    return { text, parts: 1 };
  }
  const fits = answer !== null && answer.text !== null && answer.parts === part;
  return { text: fits ? answer.text + text : null, parts: part + 1 };
}

function merged(before: Message[], news: Message[]): Message[] {
  const all = new Map(before.map((one) => [one.id, one]));
  news.forEach((one) => all.set(one.id, one));
  return [...all.values()].sort((one, other) => Date.parse(one.sentAt) - Date.parse(other.sentAt));
}

/** A draft that is among the messages is saved. */
function saved(now: Conversation, messages: Message[]): Pick<Conversation, 'messages' | 'drafts'> {
  const ids = new Set(messages.map(({ clientId }) => clientId));
  return { messages, drafts: now.drafts.filter(({ clientId }) => !ids.has(clientId)) };
}

function readUntil({ messages, mine }: Conversation, id: string): Message[] {
  const last = messages.findIndex((one) => one.id === id);
  return messages.map((one, index) => (index <= last && one.sender === mine ? { ...one, read: true } : one));
}

function withDraft(now: Conversation, wanted: string, refused: Problem | null): Conversation {
  return { ...now, drafts: now.drafts.map((one) => (one.clientId === wanted ? { ...one, refused } : one)) };
}
