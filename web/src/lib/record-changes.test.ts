import type { ServerResponse } from 'node:http';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { CookieJar } from '../../test/cookies';
import { json, serve, type TestServer } from '../../test/server';
import { changesOf } from './record-changes';
import { writeSession } from './session';

const cookies = new CookieJar();
vi.mock('next/headers', () => ({ cookies: async () => cookies }));

let server: TestServer;
let say: (response: ServerResponse) => void;
let left: Promise<void>;

beforeEach(async () => {
  let gone = () => {};
  left = new Promise((done) => {
    gone = done;
  });
  server = await serve((_request, response) => {
    response.on('close', gone);
    say(response);
  });
  vi.stubEnv('GATEWAY_URL', server.url);
  await writeSession(cookies, { accessToken: 'the-token', refreshToken: 'r', idToken: 'i', expiresAt: 1 });
});
afterEach(() => server.close());

const stream = (response: ServerResponse) => response.writeHead(200, { 'Content-Type': 'text/event-stream;charset=UTF-8' });
const next = (body: object) => `event:next\ndata:${JSON.stringify(body)}\n\n`;
const stays = () => new AbortController().signal;

it('says which parts changed, and nothing else', async () => {
  say = (response) => {
    const all = `:\n\n${next({ data: { recordChanged: 'LISTENING' } })}${next({ data: { recordChanged: 'LAB_VALUES' } })}${next({ data: { recordChanged: 'TIMELINE' } })}event:complete\ndata:{}\n\n`;
    stream(response).write(all.slice(0, 30));
    // The network cuts where it likes
    setTimeout(() => response.end(all.slice(30)), 20);
  };

  const answer = await changesOf('x1', stays());

  expect(answer.headers.get('content-type')).toBe('text/event-stream');
  expect(answer.headers.get('cache-control')).toBe('no-store, no-transform');
  expect(await answer.text()).toBe(
    ':\n\nretry: 3000\nevent: listening\ndata: -\n\n' +
      'event: changed\ndata: LAB_VALUES\n\nevent: changed\ndata: TIMELINE\n\n:\n\n',
  );
  const [asked] = server.received;
  expect(asked).toMatchObject({ method: 'POST', url: '/graphql' });
  expect(asked?.headers).toMatchObject({ accept: 'text/event-stream', authorization: 'Bearer the-token' });
  expect(JSON.parse(asked?.body ?? '')).toMatchObject({ variables: { id: 'x1' } });
});

it.each([
  { classification: 'NOT_FOUND', heard: 'event: refused\ndata: -\n\n' },
  { classification: 'FORBIDDEN', heard: 'event: refused\ndata: -\n\n' },
  // The end of the stream makes a browser connect again, after this time
  { classification: 'UNAVAILABLE', heard: 'retry: 15000\n\n' },
])('tells the browser to stop only when trying again is no use: $classification', async ({ classification, heard }) => {
  say = (response) => stream(response).write(next({ errors: [{ message: 'No', extensions: { classification } }] }));

  const answer = await changesOf('x1', stays());

  expect(await answer.text()).toBe(heard);
});

it('hangs up when the browser leaves', async () => {
  say = (response) => stream(response).write(':\n\n');
  const browser = new AbortController();
  const answer = await changesOf('x1', browser.signal);
  const reader = answer.body?.getReader();
  await reader?.read();

  browser.abort();

  await expect(reader?.read()).rejects.toThrow();
  await left;
});

it.each([
  { what: 'refuses', reply: (response: ServerResponse) => json(response, 401, {}), status: 401 },
  { what: 'answers with something else', reply: (response: ServerResponse) => json(response, 200, {}), status: 502 },
  { what: 'hangs up', reply: (response: ServerResponse) => void response.destroy(), status: 502 },
])('is an error for the browser when the gateway $what', async ({ reply, status }) => {
  say = reply;

  expect((await changesOf('x1', stays())).status).toBe(status);
});
