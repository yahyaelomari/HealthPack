import { NextResponse } from 'next/server';
import { settings } from '@/lib/settings';
import { clearDiary } from '@/preview/diary';

/** Forgets what the visitor of a preview did. A POST, so that a link on another site can't do it. */
export function POST(): NextResponse {
  const response = NextResponse.redirect(`${settings().appUrl}/`, 303);
  clearDiary(response.cookies);
  return response;
}
