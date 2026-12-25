import type { World } from './world';

/** Who a visitor can be, and which records the login stands for. */
export interface Person {
  subject: string;
  username: string;
  role: 'PATIENT' | 'PRACTITIONER' | 'PHARMACIST' | 'ADMIN';
  patientId: string | null;
  practitionerId: string | null;
}

export interface Call {
  world: World;
  who: Person;
  /** When it happens. Playing it again later must not change it, so nothing here may ask the clock. */
  now: string;
  /** A part of the path, such as the ID. */
  part: (name: string) => string;
  query: URLSearchParams;
  /** The version that the person saw, from If-Match. */
  seen: number | null;
}

/** What a service says when it refuses. */
export class Refusal extends Error {
  constructor(
    readonly status: number,
    detail: string,
    readonly more: object = {},
  ) {
    super(detail);
  }
}

type Method = 'get' | 'post' | 'put' | 'delete';
type Content<T> = T extends { content: infer C } ? C[keyof C] : undefined;
type Asked<O> = O extends { requestBody: infer B } ? Content<B> : undefined;
type Said<O> = O extends { responses: { 200: infer R } } ? Content<R> : undefined;

export interface Route {
  method: string;
  path: string;
  /** Finds the parts of the path. */
  pattern: RegExp;
  handle: (call: Call, body: never) => unknown;
  /** Changes nothing that has to be remembered. */
  forgotten: boolean;
}

/** Answers for one service. Path, body and answer are checked against its API description. */
export function service<Paths>() {
  const routes: Route[] = [];
  const add =
    (forgotten: boolean) =>
    <P extends keyof Paths & string, M extends Method & keyof Paths[P]>(
      method: M,
      path: P,
      handle: (call: Call, body: Asked<Paths[P][M]>) => Said<Paths[P][M]>,
    ) => {
      const pattern = new RegExp(`^${path.replaceAll(/\{(\w+)\}/g, '(?<$1>[^/]+)')}$`);
      routes.push({ method: method.toUpperCase(), path, pattern, handle, forgotten });
    };
  return { routes, on: add(false), onForgotten: add(true) };
}

export function found<T extends { id: string }>(list: T[], id: string, what: string): T {
  const one = list.find((each) => each.id === id);
  if (!one) {
    throw new Refusal(404, `No ${what} found with id ${id}`);
  }
  return one;
}

export function only({ who }: Call, ...roles: Person['role'][]): void {
  if (!roles.includes(who.role)) {
    throw new Refusal(403, '');
  }
}

/** A patient sees their own things, and for anybody else's there is nothing there. Who works here sees all. */
export function own({ who }: Call, patientId: string): void {
  if (who.role === 'PATIENT' && who.patientId !== patientId) {
    throw new Refusal(404, `No patient found with id ${patientId}`);
  }
}

export function asked(call: Call, name: string): string {
  const value = call.query.get(name);
  if (value === null) {
    throw new Refusal(400, `${name}: must not be blank`);
  }
  return value;
}

/** The reason that has to come with a cancellation. */
export function reasonIn({ reason }: { reason: string }): string {
  if (reason.trim() === '') {
    throw new Refusal(400, 'reason: must not be blank');
  }
  return reason;
}

const MOST = 100;

/** One page, sorted as asked, such as sort=startedAt,desc. Without that as the service does it by itself. */
export function pageOf<T extends object>({ query }: Call, list: T[], ...usual: string[]) {
  const size = Math.min(Math.max(Number(query.get('size') ?? 20), 1), MOST);
  const number = Math.max(Number(query.get('page') ?? 0), 0);
  const orders = query.has('sort') ? query.getAll('sort') : usual;
  const sorted = list.toSorted((a, b) => {
    for (const order of orders) {
      const [field = '', direction] = order.split(',');
      const difference = String(a[field as keyof T]).localeCompare(String(b[field as keyof T]), 'en');
      if (difference !== 0) {
        return direction === 'desc' ? -difference : difference;
      }
    }
    return 0;
  });
  return {
    content: sorted.slice(number * size, (number + 1) * size),
    page: { size, number, totalElements: list.length, totalPages: Math.ceil(list.length / size) },
  };
}
