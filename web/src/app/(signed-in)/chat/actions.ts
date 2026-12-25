'use server';

import { redirect } from 'next/navigation';
import type { Answer, Problem } from '@/lib/answer';
import type { History } from '@/lib/chat';
import type { Message } from '@/lib/conversation';
import { answerTo, chat } from '@/lib/gateway';

// Anyone with a login can call these with anything in them. The service finds only the caller's own rooms.

/** Opens one live connection within 30 seconds. The browser gets this and never the token. */
export async function ticket(): Promise<Answer<string>> {
  const answer = await answerTo(chat().POST('/api/v1/chat/tickets'));
  return answer.ok ? { ok: true, data: answer.data.ticket } : answer;
}

/** The newest messages, or those before one that the browser has. */
export async function history(id: string, before?: string): Promise<Answer<History>> {
  return answerTo(
    chat().GET('/api/v1/chat/rooms/{id}/messages', { params: { path: { id }, query: { before, size: 50 } } }),
  );
}

/** Whether the other side of a room is connected right now, or null when nobody knows. */
export async function isHere(id: string): Promise<boolean | null> {
  const answer = await answerTo(chat().GET('/api/v1/chat/rooms', { params: { query: { size: 100 } } }));
  return (answer.ok && answer.data.content.find((room) => room.id === id)?.online) ?? null;
}

/** For when there is no live connection. The same `clientId` twice is still one message. */
export async function send(id: string, body: string, clientId: string): Promise<Answer<Message>> {
  return answerTo(chat().POST('/api/v1/chat/rooms/{id}/messages', { params: { path: { id } }, body: { body, clientId } }));
}

export async function openRoom(
  whom: { practitionerId: string } | { patientId: string } | { assistant: true },
): Promise<Problem> {
  const answer = await answerTo(chat().POST('/api/v1/chat/rooms', { body: whom }));
  if (!answer.ok) {
    return answer.problem;
  }
  redirect(`/chat/${answer.data.id}`);
}

export async function closeRoom(id: string): Promise<Problem | null> {
  const answer = await answerTo(chat().POST('/api/v1/chat/rooms/{id}/close', { params: { path: { id } } }));
  if (!answer.ok) {
    return answer.problem;
  }
  redirect('/chat');
}
