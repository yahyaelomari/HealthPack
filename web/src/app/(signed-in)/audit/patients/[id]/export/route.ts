import { NextResponse } from 'next/server';
import { answerTo, audit, patiently } from '@/lib/gateway';
import { settings } from '@/lib/settings';

/** Passes the file on while it is being written, so a long history doesn't fill the memory here either. */
export async function GET(
  _request: Request,
  { params }: RouteContext<'/audit/patients/[id]/export'>,
): Promise<NextResponse> {
  const { id } = await params;
  const answer = await answerTo<ReadableStream | null>(
    audit().GET('/api/v1/audit/patients/{patientId}/export', {
      params: { path: { patientId: id } },
      parseAs: 'stream',
      fetch: patiently,
    }),
  );
  if (!answer.ok) {
    return NextResponse.redirect(`${settings().appUrl}/audit?patient=${encodeURIComponent(id)}&problem`);
  }
  return new NextResponse(answer.data, {
    headers: {
      'Content-Type': 'text/csv; charset=utf-8',
      'Content-Disposition': 'attachment; filename="healthpack-history.csv"',
      'Cache-Control': 'no-store',
    },
  });
}
