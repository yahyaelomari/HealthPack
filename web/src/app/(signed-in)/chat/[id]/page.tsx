import Link from 'next/link';
import { notFound } from 'next/navigation';
import button from '@/components/button.module.css';
import { Row } from '@/components/card';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { toneOf } from '@/components/star';
import { roomsOf } from '@/lib/chat';
import { me } from '@/lib/me';
import { settings } from '@/lib/settings';
import { allWords, titled } from '@/lib/words';
import { CloseRoom, WriteTo } from '../chat-buttons';
import { Room } from './room';

export const generateMetadata = () => titled('chat');

export default async function ChatRoom({ params }: PageProps<'/chat/[id]'>) {
  const [{ id }, who, t] = await Promise.all([params, me(), allWords()]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const rooms = await roomsOf(who.data);
  if (!rooms.ok) {
    return (
      <>
        <PageHead title={t('menu.chat')} back={{ href: '/chat', label: t('chat.room.all') }} />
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
      <Room
        // Another room starts from the beginning
        key={room.id}
        id={room.id}
        mine={mine}
        name={room.name}
        tone={toneOf((mine === 'PATIENT' ? room.practitionerId : room.patientId) ?? room.id)}
        closed={room.status === 'CLOSED'}
        online={room.online}
        answering={room.answering}
        assistant={room.type === 'ASSISTANT'}
        address={preview ? '' : chatUrl}
        timeZone={clinicTimeZone}
      />
      {mine === 'PRACTITIONER' && (
        <Row>
          <Link className={button.quiet} href={`/records/${room.patientId}`}>
            {t('chat.room.record')}
          </Link>
          {room.status === 'OPEN' ? (
            <CloseRoom id={room.id} />
          ) : (
            <WriteTo whom={{ patientId: room.patientId }} label={t('chat.room.reopen')} />
          )}
        </Row>
      )}
    </>
  );
}
