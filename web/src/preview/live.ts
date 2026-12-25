import type { Live, LiveState } from '@/lib/live';
import type { News } from './news';

const EVERY = 3_000;

/**
 * In the place of the live connection: asks again and again what is new, as long as somebody looks at the page. It can't
 * send anything, and then the chat sends its messages in the usual way.
 */
export function askForNews(listen: Record<string, (body: unknown) => void>, onState: (state: LiveState) => void): Live {
  let since = new Date().toISOString();
  let closed = false;
  const ask = async () => {
    if (document.hidden) {
      return;
    }
    const response = await fetch(`/preview/news?${new URLSearchParams({ since })}`).catch(() => null);
    if (closed || !response?.ok) {
      return;
    }
    const { news, until } = (await response.json()) as { news: News[]; until: string };
    since = until;
    news.forEach(({ destination, frame }) => listen[destination]?.(frame));
  };
  const timer = setInterval(() => void ask(), EVERY);
  // Not at once: whoever opens the connection hasn't kept it yet
  const start = setTimeout(() => onState('live'), 0);
  return {
    send: () => false,
    close: () => {
      closed = true;
      clearTimeout(start);
      clearInterval(timer);
    },
  };
}
