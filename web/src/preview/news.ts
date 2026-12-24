import type { RoomFrame } from '@/lib/conversation';
import { isTyping } from './chat';
import { isDangerous } from './laboratory';
import { type Person } from './routes';
import type { World } from './world';

/** Something that would come over the live connection, and where. */
export interface News {
  destination: string;
  frame: RoomFrame | { labOrderId: string };
}

/** What happened by itself after `since`: answers in the chat, and dangerous lab results. */
export function newsFor(world: World, who: Person, since: string): News[] {
  const mine = who.role === 'PATIENT' ? 'PATIENT' : 'PRACTITIONER';
  const rooms = world.rooms.filter((one) =>
    mine === 'PATIENT' ? one.patientId === who.patientId : one.practitionerId === who.practitionerId,
  );
  const chat = rooms.flatMap(({ id }) => {
    const frames: RoomFrame[] = world.messages
      .filter((one) => one.roomId === id && one.sentAt > since && one.sender !== mine)
      .flatMap((message) => [
        ...(message.sender === 'ASSISTANT' ? [] : [{ kind: 'read' as const, side: message.sender, messageId: lastBefore(world, id, message.sentAt) }]),
        { kind: 'message' as const, message },
      ]);
    if (isTyping(world, id)) {
      frames.push({ kind: 'typing', side: mine === 'PATIENT' ? 'PRACTITIONER' : 'PATIENT' });
    }
    return frames.map((frame) => ({ destination: `/topic/rooms.${id}`, frame }));
  });
  const alerts = world.labOrders
    .filter((one) => one.practitionerId === who.practitionerId && isDangerous(world, one.id))
    .filter((one) => world.labResults.some(({ labOrderId, measuredAt }) => labOrderId === one.id && measuredAt > since))
    .map(({ id }) => ({ destination: '/user/queue/alerts', frame: { labOrderId: id } }));
  return [...chat, ...alerts];
}

function lastBefore(world: World, roomId: string, at: string): string {
  return world.messages.filter((one) => one.roomId === roomId && one.sentAt < at).at(-1)?.id ?? '';
}
