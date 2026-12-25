/** Why something was refused, in a shape that can be shown, and in the reader's language. */
export interface Problem {
  status: number;
  detail: string;
  /** What the service said, in English, when this app has no translation for it. */
  original?: string;
  /** Finds the request in the logs. */
  correlationId: string | null;
}

export type Answer<T> = { ok: true; data: T } | { ok: false; problem: Problem };

/** The sentence in RFC 9457 problem details. The gateway's own refusals have no body. */
export function detailIn(body: unknown): string | null {
  if (typeof body !== 'object' || body === null || !('detail' in body)) {
    return null;
  }
  return typeof body.detail === 'string' && body.detail !== '' ? body.detail : null;
}
