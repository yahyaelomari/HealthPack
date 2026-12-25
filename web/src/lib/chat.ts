import 'server-only';
import type { components } from '@/api/chat';
import type { Answer } from './answer';
import { practitionerNames } from './appointments';
import { answerTo, chat } from './gateway';
import type { Me } from './me';
import { patientNames } from './practice';
import { words } from './words';

type Schemas = components['schemas'];
export type History = Schemas['HistoryResponse'];

export interface Room extends Omit<Schemas['RoomResponse'], 'unread'> {
  unread: number;
  /** Who is on the other side. */
  name: string;
}

/** Everyone the caller writes with, the last message first. A hundred are more than anyone can keep up with. */
export async function roomsOf({ patientId }: Pick<Me, 'patientId'>): Promise<Answer<Room[]>> {
  const answer = await answerTo(chat().GET('/api/v1/chat/rooms', { params: { query: { size: 100 } } }));
  if (!answer.ok) {
    return answer;
  }
  const rooms = answer.data.content;
  const isPatient = (room: Schemas['RoomResponse']) => room.patientId === patientId;
  const [practitioners, patients] = await Promise.all([
    practitionerNames(rooms.filter(isPatient).flatMap(({ practitionerId }) => practitionerId ?? [])),
    patientNames(rooms.filter((room) => !isPatient(room)).map((room) => room.patientId)),
  ]);
  const t = await words('chat.names');
  const nameOf = (room: Schemas['RoomResponse']) => {
    if (room.type === 'ASSISTANT') {
      return t('assistant');
    }
    return isPatient(room)
      ? (practitioners.get(room.practitionerId ?? '') ?? t('practitioner'))
      : (patients.get(room.patientId) ?? t('patient'));
  };
  return { ok: true, data: rooms.map((room) => ({ ...room, name: nameOf(room) })) };
}
