import { type NextRequest, NextResponse } from 'next/server';
import { startLogin } from '@/lib/keycloak';
import { LOGIN_COOKIE_SECONDS, loginCookie } from '@/lib/login-cookie';
import { returnPath } from '@/lib/return-to';
import { seal } from '@/lib/sealed';
import { cookieOptions, writeSession } from '@/lib/session';
import { settings } from '@/lib/settings';
import { visitorLogin } from '@/lib/visitors';
import { previewSession } from '@/preview/login';

/** Sends the browser to Keycloak. The password is typed there and never reaches this app. */
export async function GET(request: NextRequest): Promise<NextResponse> {
  const returnTo = returnPath(request.nextUrl.searchParams.get('returnTo'));
  if (settings().preview) {
    return enterPreview(request, returnTo);
  }
  try {
    const { url, pending } = await startLogin(returnTo, settings().demo ? visitorLogin(request.nextUrl.searchParams.get('as')) : undefined);
    const response = NextResponse.redirect(url);
    const sealed = await seal('login', { ...pending }, LOGIN_COOKIE_SECONDS);
    response.cookies.set(loginCookie(), sealed, cookieOptions(LOGIN_COOKIE_SECONDS));
    return response;
  } catch (error) {
    console.error('Login could not start:', error instanceof Error ? error.message : 'unknown error');
    return NextResponse.redirect(`${settings().appUrl}/login/problem?why=unavailable`);
  }
}

/** Nobody has to type a password for invented people that are only in this browser. */
async function enterPreview(request: NextRequest, returnTo: string): Promise<NextResponse> {
  const { appUrl } = settings();
  const session = previewSession(request.nextUrl.searchParams.get('as'));
  if (!session) {
    return NextResponse.redirect(`${appUrl}/login/visitor`);
  }
  const response = NextResponse.redirect(appUrl + returnTo);
  await writeSession(response.cookies, session);
  return response;
}
