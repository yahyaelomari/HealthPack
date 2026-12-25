import { type NextRequest, NextResponse } from 'next/server';
import { logoutUrl } from '@/lib/keycloak';
import { clearSession, readSession } from '@/lib/session';
import { settings } from '@/lib/settings';

const SEE_OTHER = 303;

/** A POST, so that a link or an image on another site can't log someone out. */
export async function POST(request: NextRequest): Promise<NextResponse> {
  const home = `${settings().appUrl}/`;
  const session = await readSession(request.cookies);
  if (!session) {
    // A form on another site arrives without the cookies. Clearing them here would do what it wants.
    return NextResponse.redirect(home, SEE_OTHER);
  }
  const response = NextResponse.redirect(await whereToEnd(session, home), SEE_OTHER);
  clearSession(response.cookies);
  return response;
}

async function whereToEnd(session: Parameters<typeof logoutUrl>[0], home: string): Promise<string> {
  if (settings().preview) {
    return home;
  }
  try {
    return (await logoutUrl(session)).href;
  } catch {
    // Keycloak is away: this app still forgets the login, and Keycloak's own ends by itself.
    return home;
  }
}
