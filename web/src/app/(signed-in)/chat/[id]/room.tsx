'use client';

import Link from 'next/link';
import { type KeyboardEvent, useEffect, useReducer, useRef, useState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import type { Problem } from '@/lib/answer';
import {
  changed,
  conversation,
  type Draft,
  type FailureReason,
  type Message,
  type RoomFrame,
  type Side,
} from '@/lib/conversation';
import { goLive, type Live, type LiveState } from '@/lib/live';
import { clinicTimes } from '@/lib/times';
import { history, isHere, send, ticket } from '../actions';
import styles from './room.module.css';

export interface RoomProps {
  id: string;
  /** Which side of the room this login is on. */
  mine: Side;
  /** Who is on the other side. */
  name: string;
  closed: boolean;
  online: boolean | null;
  answering: boolean;
  /** The room with the AI assistant. */
  assistant: boolean;
  address: string;
  timeZone: string;
}

interface ErrorFrame {
  status: number;
  detail: string;
  clientId: string | null;
}

const LONGEST = 4000;
const LONGEST_QUESTION = 2000;
/** Somebody who stopped typing says nothing, so their sign goes away by itself. */
const TYPING_LASTS = 5_000;
const TYPING_EVERY = 3_000;

const FAILED: Record<FailureReason, string> = {
  'consent-needed': 'The assistant may not read your documents. You can allow it in the settings, under Privacy.',
  'limit-reached': 'That were all questions for today. Tomorrow you can ask again.',
  unavailable: 'The assistant can’t answer right now. Please ask again in a few minutes.',
};

/** One conversation. The messages come from the history, and everything after that over the live connection. */
export function Room({ id, mine, name, closed, online, answering, assistant, address, timeZone }: Readonly<RoomProps>) {
  const [now, change] = useReducer(changed, null, () => conversation(mine, online, answering));
  const [state, setState] = useState<LiveState>('connecting');
  const [problem, setProblem] = useState<Problem | null>(null);
  const live = useRef<Live | null>(null);
  const drafts = useRef<Draft[]>([]);

  useEffect(() => {
    drafts.current = now.drafts;
  }, [now.drafts]);

  useEffect(() => {
    let left = false;
    const load = async () => {
      const answer = await history(id);
      if (left) {
        return;
      }
      setProblem(answer.ok ? null : answer.problem);
      if (answer.ok) {
        change({ type: 'history', ...answer.data, older: false });
      }
    };
    // Counts the news about who is here, because an answer that was asked for before the last one is too old
    let heard = 0;
    const look = async () => {
      const before = heard;
      const online = await isHere(id);
      if (!left && heard === before) {
        change({ type: 'here', online });
      }
    };
    const connection = goLive({
      address,
      ticket,
      listen: {
        [`/topic/rooms.${id}`]: (frame) => {
          heard += (frame as RoomFrame).kind === 'presence' ? 1 : 0;
          change({ type: 'frame', frame: frame as RoomFrame });
        },
        '/user/queue/errors': (frame) => {
          const { status, detail, clientId } = frame as ErrorFrame;
          if (clientId) {
            change({ type: 'refused', clientId, detail });
          } else {
            setProblem({ status, detail, correlationId: null });
          }
        },
      },
      onState: (next) => {
        setState(next);
        if (next === 'live') {
          // Only now, when nothing can be missed any more. What was on its way is sent again under the same ID
          void load();
          if (!assistant) {
            void look();
          }
          drafts.current
            .filter(({ refused }) => refused === null)
            .forEach(({ body, clientId }) => connection.send(`/app/rooms.${id}.message`, { body, clientId }));
        }
      },
    });
    live.current = connection;
    // Without a live connection the messages are there too
    void load();
    return () => {
      left = true;
      connection.close();
    };
  }, [id, address, assistant]);

  useEffect(() => {
    if (now.typing === 0) {
      return undefined;
    }
    const timer = setTimeout(() => change({ type: 'typing-over' }), TYPING_LASTS);
    return () => clearTimeout(timer);
  }, [now.typing]);

  const lastTheirs = now.messages.findLast(({ sender }) => sender !== mine)?.id;
  useEffect(() => {
    const read = () => {
      if (lastTheirs && state === 'live' && document.visibilityState === 'visible') {
        live.current?.send(`/app/rooms.${id}.read`, { messageId: lastTheirs });
      }
    };
    read();
    document.addEventListener('visibilitychange', read);
    return () => document.removeEventListener('visibilitychange', read);
  }, [id, lastTheirs, state]);

  const deliver = async (body: string, clientId: string) => {
    if (live.current?.send(`/app/rooms.${id}.message`, { body, clientId })) {
      return;
    }
    const answer = await send(id, body, clientId);
    change(
      answer.ok
        ? { type: 'frame', frame: { kind: 'message', message: answer.data } }
        : { type: 'refused', clientId, detail: answer.problem.detail },
    );
  };
  const write = (body: string) => {
    const clientId = crypto.randomUUID();
    change({ type: 'written', clientId, body });
    void deliver(body, clientId);
  };
  const again = ({ body, clientId }: Draft) => {
    change({ type: 'again', clientId });
    void deliver(body, clientId);
  };
  const older = async () => {
    const answer = await history(id, now.messages[0]?.id);
    if (answer.ok) {
      change({ type: 'history', ...answer.data, older: true });
    } else {
      setProblem(answer.problem);
    }
  };

  return (
    <section className={styles.room} aria-label={`Conversation with ${name}`}>
      <p className={styles.state} role="status">
        {stateInWords(state, assistant ? null : now.online, name)}
      </p>
      <Log end={`${now.messages.at(-1)?.id} ${now.drafts.length} ${now.answer?.parts}`}>
        {now.more && (
          <li className={styles.older}>
            <button className={button.quiet} type="button" onClick={() => void older()}>
              Show older messages
            </button>
          </li>
        )}
        {now.messages.length === 0 && now.drafts.length === 0 && (
          <li className={styles.none}>
            {assistant
              ? 'Ask about your own documents, such as what a lab report means. The assistant can be wrong, and it doesn’t replace your practitioner.'
              : 'Nothing was written yet.'}
          </li>
        )}
        {now.messages.map((one) => (
          <Bubble key={one.id} message={one} mine={one.sender === mine} name={name} timeZone={timeZone} />
        ))}
        {now.drafts.map((draft) => (
          <li key={draft.clientId} className={styles.mine}>
            <p>{draft.body}</p>
            {draft.refused === null ? (
              <small>On its way</small>
            ) : (
              <small className={styles.refused}>
                Not sent: {draft.refused}{' '}
                <button type="button" onClick={() => again(draft)}>
                  Try again
                </button>
              </small>
            )}
          </li>
        ))}
        {now.answer && (
          <li className={styles.theirs} aria-live="off">
            {now.answer.text && <p>{now.answer.text}</p>}
            <small>The assistant is writing…</small>
          </li>
        )}
      </Log>
      <p className={styles.typing} aria-live="polite">
        {now.typing > 0 && `${name} is typing…`}
      </p>
      {now.failed && (
        <p className={styles.failed} role="alert">
          {FAILED[now.failed]} {now.failed === 'consent-needed' && <Link href="/privacy">Open Privacy</Link>}
        </p>
      )}
      {problem && <ProblemNote problem={problem} />}
      {closed ? (
        <p>This conversation was ended.{mine === 'PATIENT' && ' Your practitioner can open it again.'}</p>
      ) : (
        <Writer
          longest={assistant ? LONGEST_QUESTION : LONGEST}
          waiting={now.answer !== null}
          onSend={write}
          onTyping={() => live.current?.send(`/app/rooms.${id}.typing`)}
        />
      )}
    </section>
  );
}

function stateInWords(state: LiveState, online: boolean | null, name: string): string {
  if (state === 'logged-out') {
    return 'Your login has ended. Load the page again to log in.';
  }
  if (state === 'elsewhere') {
    return 'You have this open in too many places. Come back to this page to go on here.';
  }
  if (state === 'connecting') {
    return 'Connecting…';
  }
  if (online === null) {
    return 'Connected';
  }
  return online ? `${name} is here` : `${name} isn’t here right now, and gets a notice when you write`;
}

/** Stays at the end while somebody reads the end, and stays where it is when they scrolled up. */
function Log({ end, children }: Readonly<{ end: string; children: React.ReactNode }>) {
  const list = useRef<HTMLOListElement>(null);
  const atEnd = useRef(true);
  useEffect(() => {
    if (atEnd.current && list.current) {
      list.current.scrollTop = list.current.scrollHeight;
    }
  }, [end]);
  return (
    <ol
      ref={list}
      className={styles.log}
      role="log"
      aria-label="Messages"
      tabIndex={0}
      onScroll={({ currentTarget: box }) => {
        atEnd.current = box.scrollHeight - box.scrollTop - box.clientHeight < 80;
      }}
    >
      {children}
    </ol>
  );
}

/** Text only, never HTML: React writes it as it is. */
function Bubble({
  message,
  mine,
  name,
  timeZone,
}: Readonly<{ message: Message; mine: boolean; name: string; timeZone: string }>) {
  const times = clinicTimes(timeZone);
  const today = times.isoDay(new Date()) === times.isoDay(message.sentAt);
  return (
    <li className={mine ? styles.mine : styles.theirs}>
      <span className={styles.who}>{mine ? 'You' : name}</span>
      <p>{message.body}</p>
      {message.citations.length > 0 && (
        <ul className={styles.sources} aria-label="Where this is written">
          {message.citations.map(({ documentId, page, quote }, index) => (
            <li key={`${documentId} ${page} ${index}`}>
              <a href={`/documents/${documentId}/file`}>Page {page} of your document</a>: “{quote}”
            </li>
          ))}
        </ul>
      )}
      <small>
        <time dateTime={message.sentAt}>
          {!today && `${times.day(message.sentAt)}, `}
          {times.time(message.sentAt)}
        </time>
        {mine && message.read && ', read'}
      </small>
    </li>
  );
}

function Writer({
  longest,
  waiting,
  onSend,
  onTyping,
}: Readonly<{ longest: number; waiting: boolean; onSend: (body: string) => void; onTyping: () => void }>) {
  const [text, setText] = useState('');
  const lastSign = useRef(0);
  const ready = text.trim() !== '' && !waiting;
  const submit = () => {
    if (ready) {
      onSend(text.trim());
      setText('');
    }
  };
  /** Enter sends and Shift+Enter starts a line, but not while an input method puts a character together. */
  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  };
  return (
    <form
      className={styles.writer}
      onSubmit={(event) => {
        event.preventDefault();
        submit();
      }}
    >
      <label htmlFor="message">Your message</label>
      <textarea
        id="message"
        rows={2}
        maxLength={longest}
        value={text}
        onKeyDown={onKeyDown}
        onChange={(event) => {
          setText(event.target.value);
          if (Date.now() - lastSign.current > TYPING_EVERY) {
            lastSign.current = Date.now();
            onTyping();
          }
        }}
      />
      <button className={button.main} type="submit" disabled={!ready}>
        Send
      </button>
    </form>
  );
}
