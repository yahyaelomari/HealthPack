'use client';

import Link from 'next/link';
import { type KeyboardEvent, type ReactNode, useEffect, useEffectEvent, useReducer, useRef, useState } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import fields from '@/components/fields.module.css';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, Star, type Tone } from '@/components/star';
import type { Problem } from '@/lib/answer';
import {
  changed,
  conversation,
  type Draft,
  type Message,
  type RoomFrame,
  type Side,
} from '@/lib/conversation';
import { goLive, type Live, type LiveState } from '@/lib/live';
import { refusal } from '@/lib/refusal';
import { capital, clinicTimes } from '@/lib/times';
import { history, isHere, send, ticket } from '../actions';
import styles from './room.module.css';

export interface RoomProps {
  id: string;
  /** Which side of the room this login is on. */
  mine: Side;
  /** Who is on the other side. */
  name: string;
  /** The colour of their tile. */
  tone: Tone;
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

const FAILED = { 'consent-needed': 'consent', 'limit-reached': 'limit', unavailable: 'unavailable' } as const;

/** One conversation. The messages come from the history, and everything after that over the live connection. */
export function Room(props: Readonly<RoomProps>) {
  const { id, mine, name, tone, closed, online, answering, assistant, address, timeZone } = props;
  const t = useTranslations('chat.room');
  const problems = useTranslations('problems');
  const readsEnglish = useLocale().startsWith('en');
  const [now, change] = useReducer(changed, null, () => conversation(mine, online, answering));
  const [state, setState] = useState<LiveState>('connecting');
  const [problem, setProblem] = useState<Problem | null>(null);
  const live = useRef<Live | null>(null);
  const drafts = useRef<Draft[]>([]);

  useEffect(() => {
    drafts.current = now.drafts;
  }, [now.drafts]);

  /** What the live connection refuses comes in the service's own words. */
  const refused = useEffectEvent((status: number, said: string) => refusal({ status, said }, problems, readsEnglish));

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
            change({ type: 'refused', clientId, problem: refused(status, detail) });
          } else {
            setProblem(refused(status, detail));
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
        : { type: 'refused', clientId, problem: answer.problem },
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

  const newest = `${now.messages.at(-1)?.id} ${now.drafts.length} ${now.answer?.parts} ${now.typing > 0}`;
  return (
    <section className={styles.room} aria-label={t('with', { name })}>
      <PageHead
        back={{ href: '/chat', label: t('all') }}
        lead={
          assistant ? <Star icon="assistant" tone="saffron" size={68} /> : <NameStar name={name} tone={tone} size={68} />
        }
        title={<bdi>{name}</bdi>}
        about={
          <p className={styles.state} data-here={state === 'live' && now.online === true} role="status">
            {t(`state.${stateOf(state, assistant, now.online)}`)}
          </p>
        }
      />
      <Log end={newest}>
        {now.more && (
          <li className={styles.older}>
            <button className={button.quiet} type="button" onClick={() => void older()}>
              {t('older')}
            </button>
          </li>
        )}
        {now.messages.length === 0 && now.drafts.length === 0 && (
          <li className={styles.none}>{t(assistant ? 'askAbout' : 'nothing')}</li>
        )}
        {now.messages.map((one) => (
          <Bubble key={one.id} message={one} mine={one.sender === mine} name={name} timeZone={timeZone} />
        ))}
        {now.drafts.map((draft) => (
          <li key={draft.clientId} className={styles.mine}>
            <span className={styles.who}>{t('you')}</span>
            <p dir="auto">{draft.body}</p>
            {draft.refused === null ? (
              <small>{t('onItsWay')}</small>
            ) : (
              <small className={styles.refused}>
                {t('notSent', { why: draft.refused.detail })}
                {draft.refused.original && (
                  <span lang="en" dir="ltr">
                    {draft.refused.original}
                  </span>
                )}
                <button type="button" onClick={() => again(draft)}>
                  {t('again')}
                </button>
              </small>
            )}
          </li>
        ))}
        {now.answer && (
          <li className={styles.theirs} aria-live="off">
            <span className={styles.who}>{name}</span>
            {now.answer.text && <p dir="auto">{now.answer.text}</p>}
            <small>{t('writing')}</small>
          </li>
        )}
        {now.typing > 0 && <li className={styles.typing}>{t('typing', { name })}</li>}
      </Log>
      {now.failed && (
        <div className={styles.failed} role="alert">
          <Star icon="attention" tone="saffron" size={44} />
          <p>
            {t(`failed.${FAILED[now.failed]}`)}{' '}
            {now.failed === 'consent-needed' && <Link href="/privacy">{t('openPrivacy')}</Link>}
          </p>
        </div>
      )}
      {problem && <ProblemNote problem={problem} />}
      {assistant && (
        <p className={styles.about}>
          {t.rich('switchOff', { settings: (words) => <Link href="/privacy">{words}</Link> })}
        </p>
      )}
      {closed ? (
        <p>{t(mine === 'PATIENT' ? 'endedForPatient' : 'ended')}</p>
      ) : (
        <Writer
          label={t(assistant ? 'yourQuestion' : 'yourMessage')}
          longest={assistant ? LONGEST_QUESTION : LONGEST}
          waiting={now.answer !== null}
          onSend={write}
          onTyping={() => live.current?.send(`/app/rooms.${id}.typing`)}
        />
      )}
    </section>
  );
}

function stateOf(state: LiveState, assistant: boolean, online: boolean | null) {
  if (state === 'logged-out') {
    return 'loggedOut';
  }
  if (state !== 'live') {
    return state;
  }
  if (assistant) {
    return 'assistant';
  }
  if (online === null) {
    return 'connected';
  }
  return online ? 'here' : 'away';
}

/** Stays at the end while somebody reads the end, and stays where it is when they scrolled up. */
function Log({ end, children }: Readonly<{ end: string; children: ReactNode }>) {
  const t = useTranslations('chat.room');
  const box = useRef<HTMLDivElement>(null);
  const atEnd = useRef(true);
  useEffect(() => {
    if (atEnd.current && box.current) {
      box.current.scrollTop = box.current.scrollHeight;
    }
  }, [end]);
  return (
    <div
      ref={box}
      className={styles.log}
      role="log"
      aria-label={t('messages')}
      tabIndex={0}
      onScroll={({ currentTarget: { scrollHeight, scrollTop, clientHeight } }) => {
        atEnd.current = scrollHeight - scrollTop - clientHeight < 80;
      }}
    >
      <ol>{children}</ol>
    </div>
  );
}

/** Text only, never HTML: React writes it as it is. */
function Bubble({
  message,
  mine,
  name,
  timeZone,
}: Readonly<{ message: Message; mine: boolean; name: string; timeZone: string }>) {
  const t = useTranslations('chat.room');
  const common = useTranslations('common');
  const times = clinicTimes(timeZone, useLocale());
  const { body, sentAt, citations, read } = message;
  const time = times.time(sentAt);
  const today = times.isoDay(new Date()) === times.isoDay(sentAt);
  const moment = today ? time : capital(common('at', { day: times.day(sentAt), time }));
  const when = (text: ReactNode) => <time dateTime={sentAt}>{text}</time>;
  return (
    <li className={mine ? styles.mine : styles.theirs}>
      <span className={styles.who}>{mine ? t('you') : name}</span>
      <p dir="auto">{body}</p>
      {citations.length > 0 && (
        <ul className={styles.sources} aria-label={t('sources')}>
          {citations.map(({ documentId, page, quote }, index) => (
            <li key={`${documentId} ${page} ${index}`}>
              <span className={styles.source}>{index + 1}</span>
              <div>
                <a href={`/documents/${documentId}/file`}>{t('page', { page })}</a>
                <q dir="auto">{quote}</q>
              </div>
            </li>
          ))}
        </ul>
      )}
      <small>{mine && read ? t.rich('read', { moment, when }) : when(moment)}</small>
    </li>
  );
}

function Writer({
  label,
  longest,
  waiting,
  onSend,
  onTyping,
}: Readonly<{
  label: string;
  longest: number;
  waiting: boolean;
  onSend: (body: string) => void;
  onTyping: () => void;
}>) {
  const t = useTranslations('chat.room');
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
      <div className={fields.field}>
        <label htmlFor="message">{label}</label>
        <textarea
          id="message"
          rows={2}
          maxLength={longest}
          dir="auto"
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
      </div>
      <button className={button.main} type="submit" disabled={!ready}>
        <Icon name="send" />
        {t('send')}
      </button>
    </form>
  );
}
