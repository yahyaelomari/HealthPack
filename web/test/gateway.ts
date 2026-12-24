import { vi } from 'vitest';
import type { Session } from '@/lib/session';
import { writeSession } from '@/lib/session';
import { CookieJar } from './cookies';
import { json, serve, type TestServer } from './server';

type Reply = { status?: number; body?: unknown };

/**
 * A gateway that answers from a table: "GET /api/v1/x" (without the query) → what to say.
 * Anything else is a 404. Use it with next/headers mocked to return `cookies`.
 */
export async function gatewayWith(routes: Record<string, Reply | ((body: string, query: URLSearchParams) => Reply)>) {
  const cookies = new CookieJar();
  const session: Session = { accessToken: 't', refreshToken: 'r', idToken: 'i', expiresAt: 1 };
  const server: TestServer = await serve(({ method, url, body }, response) => {
    const [path = '', query] = url.split('?');
    const route = routes[`${method} ${path}`];
    const { status = 200, body: said } = (typeof route === 'function' ? route(body, new URLSearchParams(query)) : route) ?? {
      status: 404,
      body: { detail: `nothing at ${method} ${path}` },
    };
    if (said === undefined) {
      response.writeHead(status).end();
    } else {
      json(response, status, said);
    }
  });
  vi.stubEnv('GATEWAY_URL', server.url);
  await writeSession(cookies, session);
  return { cookies, server, asked: () => server.received.map(({ method, url }) => `${method} ${url}`) };
}

export const me = (over: object = {}) => ({
  body: { subject: 's', username: 'pat.jones', roles: ['PATIENT'], patientId: 'x1', practitionerId: null, ...over },
});

export const pageOf = (content: unknown[], number = 0, totalPages = 1) => ({
  body: { content, page: { size: 20, number, totalElements: content.length, totalPages } },
});

/** What bff-graphql answers when it is asked for the names of patients: a null for one that it doesn't know. */
export const patientsNamed = (names: Record<string, string>) => (asked: string) => {
  const { ids } = (JSON.parse(asked) as { variables: { ids: string[] } }).variables;
  const patients = ids.map((id) => {
    const [firstName, lastName] = names[id]?.split(' ') ?? [];
    return firstName ? { id, firstName, lastName } : null;
  });
  return { body: { data: { patients } } };
};

/** redirect() ends a function by throwing. This gives the address it wanted. */
export async function redirectOf(work: Promise<unknown>): Promise<string> {
  try {
    await work;
  } catch (error) {
    const { digest } = error as { digest?: string };
    if (digest?.startsWith('NEXT_REDIRECT')) {
      return digest.split(';')[2] ?? '';
    }
    throw error;
  }
  throw new Error('there was no redirect');
}
