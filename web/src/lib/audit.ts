import 'server-only';
import type { components } from '@/api/audit';
import type { Answer } from './answer';
import { isFact } from './audit-words';
import { answerTo, audit } from './gateway';
import { patientNames } from './practice';
import { type ClinicTimes, parseDay, plusDays } from './times';

export type AuditEntry = components['schemas']['AuditEntryResponse'];
export type ChainCheck = components['schemas']['VerificationResponse'];

/** What to look for. Both days are the clinic's, and both count. */
export interface Wanted {
  patient?: string | undefined;
  login?: string | undefined;
  what?: string | undefined;
  from?: string | undefined;
  until?: string | undefined;
}

export interface AuditPage {
  entries: (AuditEntry & { patientName: string | null })[];
  /** The name of the patient who was asked for, if it can be shown. */
  about: string | null;
  page: number;
  totalPages: number;
}

const PAGE_SIZE = 20;
const ID = /^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i;

/** Reads the address bar. What makes no sense there is left out. */
export function wantedIn(params: Record<string, string | string[] | undefined>): Wanted {
  const { patient, login, what, from, until } = params;
  return {
    patient: idIn(patient),
    login: idIn(login),
    what: typeof what === 'string' && isFact(what) ? what : undefined,
    from: parseDay(from) ?? undefined,
    until: parseDay(until) ?? undefined,
  };
}

/** The address of the page that shows this. */
export function hrefOf(wanted: Wanted, page?: number): string {
  const query = new URLSearchParams();
  Object.entries({ ...wanted, page }).forEach(([name, value]) => {
    if (value !== undefined) {
      query.set(name, String(value));
    }
  });
  return query.size === 0 ? '/audit' : `/audit?${query}`;
}

/** What happened, newest first, with the names of the patients. */
export async function entriesFor(wanted: Wanted, page: number, times: ClinicTimes): Promise<Answer<AuditPage>> {
  const { patient, login, what, from, until } = wanted;
  const answer = await answerTo(
    audit().GET('/api/v1/audit/entries', {
      params: {
        query: {
          patientId: patient,
          actor: login,
          type: what,
          from: from && times.startOf(from),
          until: until && times.startOf(plusDays(until, 1)),
          page,
          size: PAGE_SIZE,
        },
      },
    }),
  );
  if (!answer.ok) {
    return answer;
  }
  const { content, page: shown } = answer.data;
  const names = await patientNames([patient, ...content.map((one) => one.patientId)].filter((id) => id != null));
  const nameOf = (id: string | null | undefined) => (id && names.get(id)) || null;
  return {
    ok: true,
    data: {
      entries: content.map((one) => ({ ...one, patientName: nameOf(one.patientId) })),
      about: nameOf(patient),
      page: shown.number,
      totalPages: shown.totalPages,
    },
  };
}

/** What the last check of the whole log found, or null when there was none yet. */
export async function lastCheck(): Promise<Answer<ChainCheck | null>> {
  const answer = await answerTo(audit().GET('/api/v1/audit/verification'));
  return !answer.ok && answer.problem.status === 404 ? { ok: true, data: null } : answer;
}

function idIn(text: unknown): string | undefined {
  return typeof text === 'string' && ID.test(text) ? text : undefined;
}
