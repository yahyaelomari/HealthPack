import { type NextRequest, NextResponse } from 'next/server';
import { readSession } from '@/lib/session';
import { settings } from '@/lib/settings';
import { previewNews } from '@/preview/answers';
import { personIn } from '@/preview/login';

/** What came in since the page asked for the last time. Only the preview has this: the real system has a live connection. */
export async function GET(request: NextRequest): Promise<NextResponse> {
  const session = await readSession(request.cookies);
  if (!settings().preview || !session) {
    return new NextResponse(null, { status: 404 });
  }
  const since = request.nextUrl.searchParams.get('since') ?? '';
  const news = await previewNews(personIn(session), since, request.cookies);
  return NextResponse.json(news, { headers: { 'Cache-Control': 'no-store' } });
}
