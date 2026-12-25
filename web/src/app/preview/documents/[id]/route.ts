import { asCaller } from '@/lib/gateway';
import { settings } from '@/lib/settings';
import type { Paper } from '@/preview/papers';
import { pdfOf } from '@/preview/pdf';

/** A document of the preview. The real ones are in a storage of their own. */
export async function GET(_request: Request, { params }: RouteContext<'/preview/documents/[id]'>): Promise<Response> {
  const { gatewayUrl, preview } = settings();
  const { id } = await params;
  const answer = preview ? await asCaller(new Request(`${gatewayUrl}/preview/documents/${encodeURIComponent(id)}`)) : null;
  if (!answer?.ok) {
    return new Response('There is no such document', { status: 404 });
  }
  const paper = (await answer.json()) as Paper;
  return new Response(new Uint8Array(pdfOf(paper)), {
    headers: {
      'Content-Type': 'application/pdf',
      'Content-Disposition': 'inline; filename="healthpack-preview.pdf"',
      'Cache-Control': 'no-store',
    },
  });
}
