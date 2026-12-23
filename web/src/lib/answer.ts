/** What a service said when it refused, in a shape that can be shown. */
export interface Problem {
  status: number;
  detail: string;
  /** Finds the request in the logs. */
  correlationId: string | null;
}

export type Answer<T> = { ok: true; data: T } | { ok: false; problem: Problem };

const NO_ANSWER = 'A part of HealthPack does not answer right now. Please try again in a moment.';

const GENERAL: Record<number, string> = {
  401: 'Your login has ended. Please log in again.',
  403: 'This is not open to your login.',
  404: 'This does not exist.',
  429: 'That was too many requests at once. Please wait a moment.',
  503: NO_ANSWER,
};

const UNEXPECTED = 'Something went wrong on our side. Please try again.';

export function unreachable(): Problem {
  return { status: 503, detail: NO_ANSWER, correlationId: null };
}

/** Services answer with RFC 9457 problem details. The gateway's own refusals have no body. */
export function problemOf(response: Response, body: unknown): Problem {
  const { status } = response;
  return {
    status,
    detail: detailIn(body) ?? GENERAL[status] ?? UNEXPECTED,
    correlationId: response.headers.get('X-Correlation-Id'),
  };
}

function detailIn(body: unknown): string | undefined {
  if (typeof body !== 'object' || body === null || !('detail' in body)) {
    return undefined;
  }
  return typeof body.detail === 'string' && body.detail !== '' ? body.detail : undefined;
}
