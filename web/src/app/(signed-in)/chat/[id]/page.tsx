import type { Metadata } from 'next';
import Link from 'next/link';
import { notFound } from 'next/navigation';
import { ProblemNote } from '@/components/problem-note';
import { roomsOf } from '@/lib/chat';
import { me } from '@/lib/me';
import { settings } from '@/lib/settings';
import { CloseRoom, WriteTo } from '../chat-buttons';
import { Room } from './room';

export const metadata: Metadata = { title: 'Chat' };

export default async function ChatRoom({ params }: PageProps<'/chat/[id]'>) {
  const [{ id }, who] = await Promise.all([params, me()]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const rooms = await roomsOf(who.data);
  if (!rooms.ok) {
    return (
      <>
        <h1>Chat</h1>
        <ProblemNote problem={rooms.problem} />
      </>
    );
  }
  const room = rooms.data.find((one) => one.id === id);
  if (!room) {
    notFound();
  }
  const mine = room.patientId === who.data.patientId ? 'PATIENT' : 'PRACTITIONER';
  const { chatUrl, clinicTimeZone, preview } = settings();
  return (
    <>
      <p>
        <Link href="/chat">All conversations</Link>
      </p>
      <h1>{room.name}</h1>
      <Room
        // Another room starts from the beginning
        key={room.id}
        id={room.id}
        mine={mine}
        name={room.name}
        closed={room.status === 'CLOSED'}
        online={room.online}
        answering={room.answering}
        assistant={room.type === 'ASSISTANT'}
        address={preview ? '' : chatUrl}
        timeZone={clinicTimeZone}
      />
      {mine === 'PRACTITIONER' &&
        (room.status === 'OPEN' ? (
          <CloseRoom id={room.id} />
        ) : (
          <WriteTo whom={{ patientId: room.patientId }} label="Open it again" />
        ))}
    </>
  );
}
