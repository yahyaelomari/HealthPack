import { type NextRequest, NextResponse } from 'next/server';
import { cookieOptions } from '@/lib/session';
import { settings } from '@/lib/settings';
import { isLanguage, LANGUAGE_COOKIE } from '@/words/languages';

const SEE_OTHER = 303;
const YEAR = 365 * 24 * 60 * 60;

/** Remembers the chosen language in this browser, and shows the same page again. A form, so it works without scripts. */
export async function POST(request: NextRequest): Promise<NextResponse> {
  const { appUrl } = settings();
  const chosen = (await request.formData().catch(() => null))?.get('language');
  const response = NextResponse.redirect(appUrl + pathOf(request.headers.get('referer'), appUrl), SEE_OTHER);
  if (isLanguage(chosen)) {
    response.cookies.set(LANGUAGE_COOKIE, chosen, cookieOptions(YEAR));
  }
  return response;
}

/** The page that the form was on. An address of another site leads to the start page. */
function pathOf(address: string | null, appUrl: string): string {
  const url = address && URL.canParse(address) ? new URL(address) : null;
  return url?.origin === new URL(appUrl).origin && !url.pathname.startsWith('//') ? url.pathname + url.search : '/';
}
