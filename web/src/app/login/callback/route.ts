import { type NextRequest, NextResponse } from 'next/server';
import { finishLogin, type PendingLogin } from '@/lib/keycloak';
import { loginCookie } from '@/lib/login-cookie';
import { unseal } from '@/lib/sealed';
import { cookieOptions, writeSession } from '@/lib/session';
import { settings } from '@/lib/settings';

/** Keycloak sends the browser back here, with a code that is good for one minute and one use. */
export async function GET(request: NextRequest): Promise<NextResponse> {
  const { appUrl } = settings();
  const pending = await unseal<PendingLogin>('login', request.cookies.get(loginCookie())?.value);
  if (!pending) {
    return NextResponse.redirect(`${appUrl}/login/problem?why=expired`);
  }
  try {
    const session = await finishLogin(request.nextUrl.search, pending);
    const response = NextResponse.redirect(appUrl + pending.returnTo);
    await writeSession(response.cookies, session);
    response.cookies.set(loginCookie(), '', cookieOptions(0));
    return response;
  } catch (error) {
    // The message names the failed check. It never holds the code or a token.
    console.error('Login refused:', error instanceof Error ? error.message : 'unknown error');
    return NextResponse.redirect(`${appUrl}/login/problem?why=refused`);
  }
}
