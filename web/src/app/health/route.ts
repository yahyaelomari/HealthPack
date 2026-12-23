/** For the container's health check: the app itself answers. Its services have their own checks. */
export function GET(): Response {
  return Response.json({ status: 'UP' });
}
