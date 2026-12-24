import type { Metadata } from 'next';
import Link from 'next/link';
import button from '@/components/button.module.css';
import fields from '@/components/fields.module.css';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { roomsOf } from '@/lib/chat';
import { me } from '@/lib/me';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from './chat.module.css';
import { WriteTo } from './chat-buttons';

export const metadata: Metadata = { title: 'Chat' };

export default async function Chat() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId && !who.data.practitionerId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const rooms = await roomsOf(who.data);
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <div className={fields.head}>
        <h1>Chat</h1>
        <div className={styles.start}>
          {who.data.patientId && <WriteTo whom={{ assistant: true }} label="Ask the AI assistant" />}
          <Link className={button.main} href="/chat/new">
            Write to someone
          </Link>
        </div>
      </div>
      <p className={styles.urgent}>
        Nobody watches the chat all day. In an emergency, call the emergency number of your country.
      </p>
      {!rooms.ok && <ProblemNote problem={rooms.problem} />}
      {rooms.ok && rooms.data.length === 0 && <p>No conversations yet.</p>}
      {rooms.ok && rooms.data.length > 0 && (
        <ul className={styles.rooms}>
          {rooms.data.map(({ id, name, unread, online, status, lastActivityAt }) => (
            <li key={id}>
              <Link href={`/chat/${id}`}>{name}</Link>
              {unread > 0 && <span className={styles.unread}>{unread} new</span>}
              <span className={styles.quiet}>
                {status === 'CLOSED' ? 'Ended, ' : online && 'Here now, '}
                {times.day(lastActivityAt)} at {times.time(lastActivityAt)}
              </span>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}
