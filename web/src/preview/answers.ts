import 'server-only';
import { language } from '@/lib/language';
import { type CookieReader, type CookieWriter } from '@/lib/session';
import { settings } from '@/lib/settings';
import { billing, pretend } from './billing';
import { chat, othersAnswer } from './chat';
import { clinical } from './clinical';
import { type Deed, type Diary, readDiary, writeDiary } from './diary';
import { note } from './facts';
import { answerQuestion } from './graph';
import { inLanguage } from './in-language';
import { laboratory, laboratoryAnswers } from './laboratory';
import { type News, newsFor } from './news';
import { audit, messages } from './office';
import { documents, file } from './papers';
import { identity, patients, PEOPLE } from './people';
import { pharmacy } from './pharmacy';
import { type Person, Refusal, type Route } from './routes';
import { scheduling } from './scheduling';
import { clockIn, freshWorld } from './seed';
import type { World } from './world';

const ROUTES: Route[] = [
  ...identity.routes,
  ...patients.routes,
  ...scheduling,
  ...clinical,
  ...laboratory,
  ...pharmacy,
  ...billing,
  ...pretend.routes,
  ...documents,
  ...file.routes,
  ...chat,
  ...audit.routes,
  ...messages.routes,
];

const FULL = 'The preview keeps what you do in your browser, and there is no room left';

/** Answers in the place of the gateway and everything behind it. */
export async function previewAnswer(request: Request, username: string, cookies: CookieReader & CookieWriter): Promise<Response> {
  try {
    const { status, body } = await answer(request, username, cookies);
    if (body === undefined || typeof body === 'string') {
      return new Response(body ?? null, { status });
    }
    return Response.json(inLanguage(body, await language()), { status });
  } catch (error) {
    if (error instanceof Refusal) {
      return Response.json({ status: error.status, detail: error.message, ...error.more }, { status: error.status });
    }
    throw error;
  }
}

async function answer(request: Request, username: string, cookies: CookieReader & CookieWriter) {
  const who = personNamed(username);
  const { pathname, search } = new URL(request.url);
  const now = new Date().toISOString();
  const { clinicTimeZone } = settings();
  const diary: Diary = (await readDiary(cookies)) ?? { day: clockIn(clinicTimeZone).isoDay(now), deeds: [] };
  const world = worldAfter(diary, clinicTimeZone, now);
  const text = await request.text();
  const body: unknown = text === '' ? undefined : JSON.parse(text);

  if (pathname === '/graphql') {
    const call = { world, who, now, part: () => '', query: new URLSearchParams(), seen: null };
    return { status: 200, body: { data: answerQuestion(call, body as Parameters<typeof answerQuestion>[1]) } };
  }
  const seen = request.headers.get('If-Match');
  const deed: Deed = {
    at: now,
    who: who.username,
    method: request.method,
    path: pathname + search,
    ...(body !== undefined && { body }),
    ...(seen !== null && { seen: Number(seen) }),
  };
  const { route, said } = perform(world, deed);
  if (deed.method !== 'GET' && !route.forgotten) {
    const kept = await writeDiary(cookies, { ...diary, deeds: [...diary.deeds, deed] });
    if (!kept) {
      throw new Refusal(409, FULL);
    }
  }
  return { status: said === undefined ? 204 : 200, body: said };
}

/** The first day's data, with everything that the visitor did since, and what the laboratory answered meanwhile. */
function worldAfter({ day, deeds }: Diary, zone: string, now: string): World {
  const world = freshWorld(day, zone);
  for (const deed of deeds) {
    meanwhile(world, deed.at);
    perform(world, deed);
  }
  meanwhile(world, now);
  return world;
}

/** What others did by themselves until now. */
function meanwhile(world: World, now: string): void {
  laboratoryAnswers(world, now);
  othersAnswer(world, now);
}

/** For the page that waits for news. */
export async function previewNews(username: string, since: string, cookies: CookieReader): Promise<{ news: News[]; until: string }> {
  const until = new Date().toISOString();
  const diary = await readDiary(cookies);
  const news = diary ? newsFor(worldAfter(diary, settings().clinicTimeZone, until), personNamed(username), since) : [];
  return { news: inLanguage(news, await language()), until };
}

function perform(world: World, { at, who, method, path, body, seen = undefined }: Deed) {
  const { pathname, searchParams } = new URL(path, 'http://preview.invalid');
  for (const route of ROUTES) {
    const parts = route.method === method ? route.pattern.exec(pathname) : null;
    if (parts) {
      const call = {
        world,
        who: personNamed(who),
        now: at,
        part: (name: string) => decodeURIComponent(parts.groups?.[name] ?? ''),
        query: searchParams,
        seen: seen ?? null,
      };
      const said = route.handle(call, body as never);
      note(world, `${method} ${route.path}`, at, call.who, said);
      return { route, said };
    }
  }
  throw new Refusal(501, 'This part is not in the preview yet');
}

function personNamed(username: string): Person {
  const person = PEOPLE.find((one) => one.username === username);
  if (!person) {
    throw new Refusal(401, '');
  }
  return person;
}
