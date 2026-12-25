import { NextResponse } from 'next/server';
import { answerTo, patients } from '@/lib/gateway';
import { settings } from '@/lib/settings';

/** Who a patient is, as FHIR R4, which other hospital systems can read. */
export async function GET(_request: Request, { params }: RouteContext<'/patients/[id]/fhir'>): Promise<NextResponse> {
  const { id } = await params;
  const answer = await answerTo(
    patients().GET('/api/v1/patients/{id}/fhir', { params: { path: { id } }, parseAs: 'stream' }),
  );
  if (!answer.ok) {
    return NextResponse.redirect(`${settings().appUrl}/patients/${encodeURIComponent(id)}?problem`);
  }
  return new NextResponse(answer.data, {
    headers: {
      'Content-Type': 'application/fhir+json; charset=utf-8',
      'Content-Disposition': `attachment; filename="healthpack-patient-${id.replaceAll(/[^\w-]/g, '')}.json"`,
      'Cache-Control': 'no-store',
    },
  });
}
