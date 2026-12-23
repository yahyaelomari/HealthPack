import 'server-only';
import createClient, { type ClientOptions } from 'openapi-fetch';
import { cookies } from 'next/headers';
import type { paths as DocumentPaths } from '@/api/document';
import type { paths as IdentityPaths } from '@/api/identity';
import type { paths as NotificationPaths } from '@/api/notification';
import type { paths as PatientPaths } from '@/api/patient';
import type { paths as SchedulingPaths } from '@/api/scheduling';
import { type Answer, problemOf, unreachable } from './answer';
import { readSession } from './session';
import { settings } from './settings';

const MILLISECONDS_TO_ANSWER = 10_000;

/** What openapi-fetch gives back: one of the two bodies, and the response they came in. */
interface Reply<T> {
  data?: T;
  error?: unknown;
  response: Response;
}

/** Calls the gateway as the person who is logged in. Nothing is cached: these are patient records. */
async function asCaller(request: Request): Promise<Response> {
  const session = await readSession(await cookies());
  const headers = new Headers(request.headers);
  if (session) {
    headers.set('Authorization', `Bearer ${session.accessToken}`);
  }
  return fetch(new Request(request, { headers }), {
    cache: 'no-store',
    signal: AbortSignal.timeout(MILLISECONDS_TO_ANSWER),
  });
}

function options(): ClientOptions {
  return { baseUrl: settings().gatewayUrl, fetch: asCaller };
}

export const documents = () => createClient<DocumentPaths>(options());
export const identity = () => createClient<IdentityPaths>(options());
export const notifications = () => createClient<NotificationPaths>(options());
export const patients = () => createClient<PatientPaths>(options());
export const scheduling = () => createClient<SchedulingPaths>(options());

/** Waits for a call and turns every way it can go wrong into a problem a page can show. */
export async function answerTo<T>(call: Promise<Reply<T>>): Promise<Answer<T>> {
  let reply: Reply<T>;
  try {
    reply = await call;
  } catch {
    return { ok: false, problem: unreachable() };
  }
  const { data, error, response } = reply;
  if (!response.ok) {
    return { ok: false, problem: problemOf(response, error) };
  }
  return { ok: true, data: data as T };
}
