import 'server-only';
import { cookies } from 'next/headers';
import { readSession } from './session';
import { settings } from './settings';

const QUESTION = 'subscription Changes($id: ID!) { recordChanged(patientId: $id) }';

/** Longer than bff-graphql keeps a connection, so that it ends it in order. */
const LONGEST = 31 * 60_000;

const FOR_GOOD = new Set(['FORBIDDEN', 'NOT_FOUND', 'BAD_REQUEST']);

interface News {
  data?: { recordChanged?: string } | null;
  errors?: { extensions?: { classification?: string } }[];
}

/**
 * Which parts of a record change, for as long as the browser listens. The connection to bff-graphql is held here, because
 * it needs the token, and the browser never gets that. Values don't travel here: the page asks for them again.
 */
export async function changesOf(patientId: string, browserLeft: AbortSignal): Promise<Response> {
  if (settings().preview) {
    // Nobody else changes anything there
    return new Response('event: refused\ndata: -\n\n', { headers: { 'content-type': 'text/event-stream' } });
  }
  const session = await readSession(await cookies());
  const answer = await fetch(`${settings().gatewayUrl}/graphql`, {
    method: 'POST',
    headers: {
      accept: 'text/event-stream',
      'content-type': 'application/json',
      ...(session && { authorization: `Bearer ${session.accessToken}` }),
    },
    body: JSON.stringify({ query: QUESTION, variables: { id: patientId } }),
    cache: 'no-store',
    signal: AbortSignal.any([browserLeft, AbortSignal.timeout(LONGEST)]),
  }).catch(() => null);
  if (!answer?.ok || !answer.body || !answer.headers.get('content-type')?.startsWith('text/event-stream')) {
    await answer?.body?.cancel();
    return new Response(null, { status: answer && !answer.ok ? answer.status : 502 });
  }
  const forTheBrowser = answer.body
    .pipeThrough(new TextDecoderStream())
    .pipeThrough(inItsWords())
    .pipeThrough(new TextEncoderStream());
  return new Response(forTheBrowser, {
    headers: {
      'content-type': 'text/event-stream',
      // no-transform, because compressing it would hold the news back
      'cache-control': 'no-store, no-transform',
    },
  });
}

/**
 * From GraphQL's events to three of our own: "listening" says that nothing is missed from now on, "changed" names a part,
 * and "refused" says that trying again is no use.
 */
function inItsWords(): TransformStream<string, string> {
  let rest = '';
  return new TransformStream({
    transform(text, out) {
      const events = (rest + text).replaceAll('\r\n', '\n').split('\n\n');
      rest = events.pop() ?? '';
      for (const event of events) {
        const lines = event.split('\n');
        const data = lines.filter((line) => line.startsWith('data:')).map((line) => line.slice('data:'.length).trim());
        const news = lines.some((line) => /^event: ?next$/.test(line)) ? (JSON.parse(data.join('\n')) as News) : null;
        if (news?.errors) {
          const forGood = news.errors.some(({ extensions }) => FOR_GOOD.has(extensions?.classification ?? ''));
          // A browser connects again by itself. When a service is down, not every few seconds
          out.enqueue(forGood ? 'event: refused\ndata: -\n\n' : 'retry: 15000\n\n');
          out.terminate();
          return;
        }
        out.enqueue(eventFor(news?.data?.recordChanged));
      }
    },
  });
}

function eventFor(change: string | undefined): string {
  if (change === 'LISTENING') {
    return 'retry: 3000\nevent: listening\ndata: -\n\n';
  }
  // Everything else keeps the connection open, and the browser ignores it
  return change ? `event: changed\ndata: ${change}\n\n` : ':\n\n';
}
