import { type NextRequest, NextResponse } from 'next/server';
import { startLogin } from '@/lib/keycloak';
import { LOGIN_COOKIE_SECONDS, loginCookie } from '@/lib/login-cookie';
import { returnPath } from '@/lib/return-to';
import { seal } from '@/lib/sealed';
import { cookieOptions } from '@/lib/session';
import { settings } from '@/lib/settings';
import { visitorLogin } from '@/lib/visitors';

/** Sends the browser to Keycloak. The password is typed there and never reaches this app. */
export async function GET(request: NextRequest): Promise<NextResponse> {
  const returnTo = returnPath(request.nextUrl.searchParams.get('returnTo'));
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
