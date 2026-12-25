import 'server-only';
import { print } from '@0no-co/graphql.web';
import { initGraphQLTada, type TadaDocumentNode } from 'gql.tada';
import type { introspection } from '@/api/bff';
import type { Answer, Problem } from './answer';
import { answerTo, asCaller } from './gateway';
import { problem } from './problems';
import { settings } from './settings';

/** Queries are checked against openapi/bff.graphql: a field that doesn't exist fails the build. */
export const graphql = initGraphQLTada<{
  introspection: introspection;
  scalars: { Date: string; DateTime: string; Decimal: string };
}>();

export interface Part<T> {
  data: T;
  /** Why something is missing, by its path, such as "patient.labValues". */
  problems: Readonly<Record<string, Problem>>;
}

interface GraphQLError {
  message?: string;
  path?: (string | number)[];
  extensions?: { classification?: string };
}

const STATUS: Record<string, number> = { BAD_REQUEST: 400, FORBIDDEN: 403, NOT_FOUND: 404, UNAVAILABLE: 503 };

/**
 * Asks bff-graphql. GraphQL answers 200 even when a part is missing: what came is shown, and the problems say what
 * happened to the rest.
 */
export async function ask<T, V>(document: TadaDocumentNode<T, V>, variables: V): Promise<Answer<Part<T>>> {
  const answer = await answerTo<{ data?: T | null; errors?: GraphQLError[] }>(post(print(document), variables));
  if (!answer.ok) {
    return answer;
  }
  const { data, errors = [] } = answer.data;
  if (!data) {
    return { ok: false, problem: await problemOf(errors[0]) };
  }
  const problems = Object.fromEntries(
    await Promise.all(errors.map(async (error) => [(error.path ?? []).join('.'), await problemOf(error)] as const)),
  );
  return { ok: true, data: { data, problems } };
}

async function post(query: string, variables: unknown) {
  const response = await asCaller(
    new Request(`${settings().gatewayUrl}/graphql`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', accept: 'application/json' },
      body: JSON.stringify({ query, variables }),
    }),
  );
  const body: unknown = await response.json().catch(() => null);
  return response.ok ? { data: body as never, response } : { error: body, response };
}

function problemOf(error: GraphQLError | undefined): Promise<Problem> {
  return problem(STATUS[error?.extensions?.classification ?? ''] ?? 500, error?.message || null);
}
