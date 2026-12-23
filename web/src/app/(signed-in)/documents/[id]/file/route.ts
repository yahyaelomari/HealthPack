import { NextResponse } from 'next/server';
import { linkTo } from '@/lib/documents';
import { settings } from '@/lib/settings';

/** Asks for a fresh link and follows it at once, so the link is never part of a page. */
export async function GET(_request: Request, { params }: RouteContext<'/documents/[id]/file'>): Promise<NextResponse> {
  const { id } = await params;
  const link = await linkTo(id);
  const response = NextResponse.redirect(link.ok ? link.data : `${settings().appUrl}/documents?problem`);
  // The address opens the file for anyone: no copy of this answer may stay in a cache.
  response.headers.set('Cache-Control', 'no-store');
  return response;
}
