import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { Icon } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, STAR, Star, toneOf } from '@/components/star';
import { type Room, roomsOf } from '@/lib/chat';
import { clock } from '@/lib/clock';
import { me } from '@/lib/me';
import { capital } from '@/lib/times';
import { allWords, titled } from '@/lib/words';
import styles from './chat.module.css';
import { WriteTo } from './chat-buttons';

export const generateMetadata = () => titled('chat');

export default async function Chat() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, practitionerId, roles } = who.data;
  if (!patientId && !practitionerId) {
    return <NotLinked roles={roles} />;
  }
  const [rooms, t] = await Promise.all([roomsOf(who.data), allWords()]);
  const asksAssistant = patientId && !(rooms.ok && rooms.data.some(({ type }) => type === 'ASSISTANT'));
  return (
    <>
      <PageHead title={t('menu.chat')}>
        <Link className={button.main} href="/chat/new">
          <Icon name="plus" />
          {patientId ? t('titles.chatNew') : t('chat.list.toPatient')}
        </Link>
      </PageHead>
      {!rooms.ok && <ProblemNote problem={rooms.problem} />}
      <Card tight>
        {rooms.ok && rooms.data.length === 0 && <p className={styles.none}>{t('chat.list.none')}</p>}
        <Items label={t('chat.room.all')}>
          {rooms.ok &&
            rooms.data.map((room) => <OneRoom key={room.id} room={room} asPatient={room.patientId === patientId} />)}
          {asksAssistant && (
            <Item
              lead={<Star icon="assistant" tone="saffron" size={64} />}
              title={t('chat.names.assistant')}
              about={t('chat.list.assistantDoes')}
            >
              <WriteTo whom={{ assistant: true }} label={t('chat.list.ask')} about={t('chat.list.askAssistant')} />
            </Item>
          )}
        </Items>
      </Card>
      <Card shade="saffron">
        <div className={styles.emergency}>
          <Star icon="alert" tone="saffron" size={48} />
          <p>{t('chat.list.emergency')}</p>
        </div>
      </Card>
    </>
  );
}

async function OneRoom({ room, asPatient }: Readonly<{ room: Room; asPatient: boolean }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  const { id, type, name, unread, online, status, lastActivityAt } = room;
  const other = (asPatient ? room.practitionerId : room.patientId) ?? id;
  const last = capital(t('common.at', { day: times.day(lastActivityAt), time: times.time(lastActivityAt) }));
  return (
    <Item
      href={`/chat/${id}`}
      shade={unread > 0 ? 'saffron' : undefined}
      lead={
        type === 'ASSISTANT' ? (
          <Star icon="assistant" tone="saffron" size={64} edge={unread > 0 ? 'white' : undefined} />
        ) : (
          <NameStar name={name} tone={toneOf(other)} size={64} />
        )
      }
      title={<bdi>{name}</bdi>}
      about={last}
    >
      {unread > 0 && <strong>{t('chat.list.unread', { count: unread })}</strong>}
      {status === 'CLOSED' && t('chat.list.ended')}
      {status !== 'CLOSED' && online && (
        <span className={styles.here}>
          <svg viewBox="0 0 100 100" aria-hidden="true">
            <path d={STAR} />
          </svg>
          {t('chat.list.here')}
        </span>
      )}
    </Item>
  );
}
