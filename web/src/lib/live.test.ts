import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { goLive } from './live';

const made = vi.hoisted(() => ({ client: null as unknown as Fake }));
interface Fake {
  active: boolean;
  connected: boolean;
  brokerURL?: string;
  beforeConnect: () => Promise<void>;
  onConnect: () => void;
  onWebSocketClose: () => void;
  subscribe: ReturnType<typeof vi.fn>;
  publish: ReturnType<typeof vi.fn>;
  deactivate: () => Promise<void>;
}
vi.mock('@stomp/stompjs', () => ({
  ReconnectionTimeMode: { EXPONENTIAL: 1 },
  Client: class {
    active = false;
    connected = false;
    subscribe = vi.fn();
    publish = vi.fn();
    constructor() {
      made.client = this as unknown as Fake;
    }
    activate() {
      this.active = true;
    }
    async deactivate() {
      this.active = false;
    }
  },
}));

const refused = (status: number) => ({ ok: false as const, problem: { status, detail: '', correlationId: null } });
const ticket = vi.fn();
const onState = vi.fn();
const take = vi.fn();
const start = () => goLive({ address: 'wss://clinic.example/ws/chat', ticket, listen: { '/topic/a': take }, onState });

beforeEach(() => {
  vi.useFakeTimers();
  [ticket, onState, take].forEach((one) => one.mockReset());
});
afterEach(() => vi.useRealTimers());

describe('a live connection', () => {
  it('opens with a new ticket each time, also when getting one failed at first', async () => {
    ticket.mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(refused(503));
    ticket.mockResolvedValueOnce({ ok: true, data: 'a+b' });
    start();
    const ready = made.client.beforeConnect();
    await vi.advanceTimersByTimeAsync(3_000);
    await ready;

    expect(ticket).toHaveBeenCalledTimes(3);
    expect(made.client.brokerURL).toBe('wss://clinic.example/ws/chat?ticket=a%2Bb');
  });

  it('gives up when the login has ended', async () => {
    ticket.mockResolvedValue(refused(401));
    start();
    await made.client.beforeConnect();

    expect(onState).toHaveBeenCalledWith('logged-out');
    expect(made.client.active).toBe(false);
  });

  it('stops asking for tickets when the page is left', async () => {
    ticket.mockResolvedValue(refused(503));
    const live = start();
    const ready = made.client.beforeConnect();
    await vi.advanceTimersByTimeAsync(1_000);
    live.close();
    await vi.advanceTimersByTimeAsync(60_000);
    await ready;

    expect(ticket.mock.calls.length).toBeLessThan(4);
  });

  it('listens before it says that it is there, and hands over what arrives', () => {
    start();
    onState.mockImplementation(() => expect(made.client.subscribe).toHaveBeenCalled());
    made.client.onConnect();
    expect(onState).toHaveBeenCalledWith('live');
    made.client.subscribe.mock.calls[0]?.[1]({ body: '{"kind":"typing"}' });
    expect(take).toHaveBeenCalledWith({ kind: 'typing' });

    made.client.onWebSocketClose();
    expect(onState).toHaveBeenLastCalledWith('connecting');
  });

  it('says so when it could not send', () => {
    const live = start();
    expect(live.send('/app/a', { body: 'Hi' })).toBe(false);
    expect(made.client.publish).not.toHaveBeenCalled();

    made.client.connected = true;
    expect(live.send('/app/a', { body: 'Hi' })).toBe(true);
    expect(made.client.publish).toHaveBeenCalledWith(expect.objectContaining({ destination: '/app/a', body: '{"body":"Hi"}' }));
  });
});
