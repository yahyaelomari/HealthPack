import { Client, ReconnectionTimeMode } from '@stomp/stompjs';
import { askForNews } from '@/preview/live';
import type { Answer } from './answer';

export type LiveState = 'connecting' | 'live' | 'elsewhere' | 'logged-out';

export interface Live {
  /** False when there is no connection right now. Then nothing was sent. */
  send(destination: string, body?: object): boolean;
  close(): void;
}

interface Wishes {
  /** Where the connection goes, such as wss://clinic.example/ws/chat. Empty in the preview, which has none */
  address: string;
  /** Opens one connection. Asked for again each time, because a ticket works once. */
  ticket: () => Promise<Answer<string>>;
  /** What to listen to, and what to do with what arrives. */
  listen: Record<string, (body: unknown) => void>;
  onState: (state: LiveState) => void;
}

const HEARTBEAT = 10_000;
const LONGEST_WAIT = 30_000;
const LISTENING = 'listening';
/** This login has opened too many connections, and this one was the oldest. */
const OPENED_ELSEWHERE = 4001;

/**
 * Keeps a live connection open until it is closed: after half an hour and after every loss it connects again. Only when
 * it had to go because of other tabs, it waits until somebody comes back to this one. By itself it would end the next
 * tab, which would come back too, and so on for ever.
 */
export function goLive({ address, ticket, listen, onState }: Wishes): Live {
  if (address === '') {
    return askForNews(listen, onState);
  }
  const client = new Client({
    heartbeatIncoming: HEARTBEAT,
    heartbeatOutgoing: HEARTBEAT,
    reconnectDelay: 1_000,
    maxReconnectDelay: LONGEST_WAIT,
    reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
  });
  // The library doesn't try again when this fails, so it doesn't end before there is a ticket or no hope
  client.beforeConnect = async () => {
    for (let wait = 1_000; client.active; wait = Math.min(wait * 2, LONGEST_WAIT)) {
      const answer = await ticket().catch(() => null);
      if (answer?.ok) {
        client.brokerURL = `${address}?ticket=${encodeURIComponent(answer.data)}`;
        return;
      }
      if (answer && (answer.problem.status === 401 || answer.problem.status === 403)) {
        onState('logged-out');
        await client.deactivate();
        return;
      }
      await new Promise((done) => setTimeout(done, wait));
    }
  };
  client.onConnect = () => {
    // Only when RabbitMQ really listens for us: what is sent before that is lost. It takes the subscriptions one after
    // the other, so its receipt for the last one counts for all of them
    client.watchForReceipt(LISTENING, () => onState('live'));
    const subscriptions = Object.entries(listen);
    subscriptions.forEach(([destination, take], i) =>
      client.subscribe(
        destination,
        ({ body }) => take(JSON.parse(body)),
        i === subscriptions.length - 1 ? { receipt: LISTENING } : {},
      ),
    );
  };
  const comeBack = () => {
    if (!document.hidden) {
      stopWaiting();
      onState('connecting');
      client.activate();
    }
  };
  const stopWaiting = () => {
    document.removeEventListener('visibilitychange', comeBack);
    window.removeEventListener('focus', comeBack);
  };
  client.onWebSocketClose = (end?: CloseEvent) => {
    if (!client.active) {
      return;
    }
    if (end?.code === OPENED_ELSEWHERE) {
      void client.deactivate();
      document.addEventListener('visibilitychange', comeBack);
      window.addEventListener('focus', comeBack);
      onState('elsewhere');
    } else {
      onState('connecting');
    }
  };
  client.activate();
  return {
    send: (destination, body) => {
      if (!client.connected) {
        return false;
      }
      client.publish({
        destination,
        ...(body && { body: JSON.stringify(body), headers: { 'content-type': 'application/json' } }),
      });
      return true;
    },
    close: () => {
      stopWaiting();
      void client.deactivate();
    },
  };
}
