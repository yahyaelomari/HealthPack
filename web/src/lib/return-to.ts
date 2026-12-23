/**
 * A path inside this app, or the start page. Anything that could lead to another
 * site is refused, so a login link can't be used to send someone elsewhere.
 */
export function returnPath(wanted: string | null | undefined): string {
  const home = '/';
  if (!wanted?.startsWith('/')) {
    return home;
  }
  const here = 'http://app.invalid';
  const url = URL.canParse(wanted, here) ? new URL(wanted, here) : null;
  if (url?.origin !== here || url.pathname.startsWith('//')) {
    return home;
  }
  // Back to the login itself would go round in circles.
  return /^\/(login|logout)(\/|$)/.test(url.pathname) ? home : url.pathname + url.search;
}
