import 'server-only';
import { settings } from '@/lib/settings';

const LONGEST = 2_500;
const KEPT = 15_000;

let last: { at: number; answers: boolean } | undefined;

/** The address of the real system when it is on, asked at most every 15 seconds. Null when it is off. */
export async function realSite(): Promise<string | null> {
  const { realSiteUrl } = settings();
  if (!realSiteUrl) {
    return null;
  }
  if (!last || Date.now() - last.at > KEPT) {
    last = { at: Date.now(), answers: await answers(realSiteUrl) };
  }
  return last.answers ? realSiteUrl : null;
}

async function answers(address: string): Promise<boolean> {
  try {
    const response = await fetch(`${address}/health`, { cache: 'no-store', signal: AbortSignal.timeout(LONGEST) });
    return response.ok;
  } catch {
    return false;
  }
}
