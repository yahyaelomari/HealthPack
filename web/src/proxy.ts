import { type NextRequest, NextResponse } from 'next/server';
import { contentSecurityPolicy } from '@/lib/csp';
import { renew } from '@/lib/keycloak';
import { clearSession, readSession, type Session, writeSession } from '@/lib/session';
import { settings } from '@/lib/settings';

/** Renewed this long before it ends, so that it doesn't run out between here and the service. */
const SECONDS_TO_SPARE = 30;

const OPEN_TO_EVERYONE = /^\/(login|logout|language)(\/|$)/;

/**
 * Runs before every page: sends people without a login to Keycloak, and renews an
 * access token that is about to end. It only decides who has to log in. What someone
 * may see is decided by the gateway and the services, for every single request.
 */
export async function proxy(request: NextRequest): Promise<NextResponse> {
  const session = await readSession(request.cookies);
  if (!session) {
    return OPEN_TO_EVERYONE.test(request.nextUrl.pathname) ? carryOn(request) : toLogin(request);
  }
  if (session.expiresAt - Date.now() / 1000 > SECONDS_TO_SPARE) {
    return carryOn(request);
  }

  let renewed: Session | null;
  try {
    renewed = await renew(session);
  } catch {
    // Keycloak is away. The page still opens, and says so when the old token is refused.
    return carryOn(request);
  }
  if (!renewed) {
    const response = toLogin(request);
    clearSession(response.cookies);
    return response;
  }
  // Into the request, for the page that renders now, and into the response, for the browser.
  await writeSession({ set: (name, value) => request.cookies.set(name, value) }, renewed);
  const response = carryOn(request);
  await writeSession(response.cookies, renewed);
  return response;
}

function toLogin(request: NextRequest): NextResponse {
  // An open page that listens for changes. It would follow a redirect, and begin a login that nobody sees
  if (request.headers.get('accept') === 'text/event-stream') {
    return new NextResponse(null, { status: 401 });
  }
  // A button on an open page. It couldn't follow a redirect to Keycloak either. Without a login the gateway refuses what
  // it asks for, and the page then says that the login has ended, with everything still there that was typed
  if (request.method === 'POST' && request.headers.has('next-action')) {
    return carryOn(request);
  }
  const { appUrl, demo, preview } = settings();
  const login = new URL(demo || preview ? `${appUrl}/login/visitor` : `${appUrl}/login`);
  // A form can't be sent again after the login, so only a page is worth returning to.
  if (request.method === 'GET') {
    login.searchParams.set('returnTo', request.nextUrl.pathname + request.nextUrl.search);
  }
  return NextResponse.redirect(login, 303);
}

function carryOn(request: NextRequest): NextResponse {
  const nonce = btoa(crypto.randomUUID());
  const policy = contentSecurityPolicy(nonce);
  const headers = new Headers(request.headers);
  // Next.js reads the nonce from here and puts it on its own scripts.
  headers.set('Content-Security-Policy', policy);
  const response = NextResponse.next({ request: { headers } });
  response.headers.set('Content-Security-Policy', policy);
  return response;
}

export const config = {
  // Files that are the same for everyone. Browsers ask for some of them without the login.
  matcher: [
    '/((?!_next/|icons/|zellige/|(?:icon\\.svg|apple-icon\\.png|manifest\\.webmanifest|service-worker\\.js|offline\\.html|health)$).*)',
  ],
};
