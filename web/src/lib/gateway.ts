import 'server-only';
import createClient, { type ClientOptions } from 'openapi-fetch';
import { cookies } from 'next/headers';
import type { paths as AuditPaths } from '@/api/audit';
import type { paths as BillingPaths } from '@/api/billing';
import type { paths as ChatPaths } from '@/api/chat';
import type { paths as ClinicalPaths } from '@/api/clinical';
import type { paths as DocumentPaths } from '@/api/document';
import type { paths as IdentityPaths } from '@/api/identity';
import type { paths as LabPaths } from '@/api/lab';
import type { paths as NotificationPaths } from '@/api/notification';
import type { paths as PatientPaths } from '@/api/patient';
import type { paths as PharmacyPaths } from '@/api/pharmacy';
import type { paths as SchedulingPaths } from '@/api/scheduling';
import { personIn } from '@/preview/login';
import { type Answer, detailIn } from './answer';
import { ownProblem, problem } from './problems';
import { readSession } from './session';
import { settings } from './settings';

const MILLISECONDS_TO_ANSWER = 10_000;
/** As long as the gateway waits for audit-service, and a moment more, so that its answer arrives and not our own. */
const MILLISECONDS_FOR_THE_WHOLE_LOG = 125_000;

/** What openapi-fetch gives back: one of the two bodies, and the response they came in. */
interface Reply<T> {
  data?: T;
  error?: unknown;
  response: Response;
}

/** Calls the gateway as the person who is logged in. */
export function asCaller(request: Request): Promise<Response> {
  return send(request, AbortSignal.timeout(MILLISECONDS_TO_ANSWER));
}

/** The same for what reads the whole audit log, which only grows. Once the answer begins, it may take as long as it needs. */
export async function patiently(request: Request): Promise<Response> {
  const tooLate = new AbortController();
  const timer = setTimeout(() => tooLate.abort(), MILLISECONDS_FOR_THE_WHOLE_LOG);
  try {
    return await send(request, tooLate.signal);
  } finally {
    clearTimeout(timer);
  }
}

/** Nothing is cached: these are patient records. */
async function send(request: Request, signal: AbortSignal): Promise<Response> {
  const jar = await cookies();
  const session = await readSession(jar);
  if (settings().preview) {
    const { previewAnswer } = await import('@/preview/answers');
    return previewAnswer(request, personIn(session), jar);
  }
  const headers = new Headers(request.headers);
  if (session) {
    headers.set('Authorization', `Bearer ${session.accessToken}`);
  }
  return fetch(new Request(request, { headers }), { cache: 'no-store', signal });
}

function options(): ClientOptions {
  return { baseUrl: settings().gatewayUrl, fetch: asCaller };
}

export const audit = () => createClient<AuditPaths>(options());
export const billing = () => createClient<BillingPaths>(options());
export const chat = () => createClient<ChatPaths>(options());
export const clinical = () => createClient<ClinicalPaths>(options());
export const documents = () => createClient<DocumentPaths>(options());
export const identity = () => createClient<IdentityPaths>(options());
export const lab = () => createClient<LabPaths>(options());
export const notifications = () => createClient<NotificationPaths>(options());
export const patients = () => createClient<PatientPaths>(options());
export const pharmacy = () => createClient<PharmacyPaths>(options());
export const scheduling = () => createClient<SchedulingPaths>(options());

/** Waits for a call and turns every way it can go wrong into a problem a page can show. */
export async function answerTo<T>(call: Promise<Reply<T>>): Promise<Answer<T>> {
  let reply: Reply<T>;
  try {
    reply = await call;
  } catch {
    return { ok: false, problem: await ownProblem(503, 'noAnswer') };
  }
  const { data, error, response } = reply;
  if (!response.ok) {
    return {
      ok: false,
      problem: await problem(response.status, detailIn(error), response.headers.get('X-Correlation-Id')),
    };
  }
  return { ok: true, data: data as T };
}
