import 'server-only';
import type { Problem } from './answer';
import { language } from './language';
import { refusal } from './refusal';
import type { ProblemKey } from './service-sentences';
import { words } from './words';

/** A refusal of a service, for what is rendered on the server. `said` is its own sentence, in English. */
export async function problem(status: number, said: string | null, correlationId: string | null = null): Promise<Problem> {
  return refusal({ status, said, correlationId }, await words('problems'), (await language()) === 'en');
}

/** A refusal of this app itself. */
export async function ownProblem(status: number, key: ProblemKey): Promise<Problem> {
  return { status, detail: (await words('problems'))(key), correlationId: null };
}
