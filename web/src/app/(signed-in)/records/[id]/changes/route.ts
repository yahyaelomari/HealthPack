import { changesOf } from '@/lib/record-changes';

/** What an open record page listens to. bff-graphql decides who may. */
export async function GET(request: Request, { params }: RouteContext<'/records/[id]/changes'>): Promise<Response> {
  const { id } = await params;
  return changesOf(id, request.signal);
}
