import 'server-only';
import { settings } from './settings';

/** Only this app's own scripts run, and only the ones the server marked for this very answer. */
export function contentSecurityPolicy(nonce: string): string {
  const { appUrl, chatUrl, issuer } = settings();
  const development = process.env.NODE_ENV === 'development';
  const rules = [
    "default-src 'self'",
    // React's error overlay needs eval, in development alone.
    `script-src 'self' 'nonce-${nonce}' 'strict-dynamic'${development ? " 'unsafe-eval'" : ''}`,
    `style-src 'self' ${development ? "'unsafe-inline'" : `'nonce-${nonce}'`}`,
    "img-src 'self' data:",
    "font-src 'self'",
    `connect-src 'self' ${new URL(chatUrl).origin}`,
    "object-src 'none'",
    "base-uri 'none'",
    // Logging out is a form whose answer leads to Keycloak, and paying is one that leads to Stripe.
    `form-action 'self' ${new URL(issuer).origin} https://checkout.stripe.com`,
    "frame-ancestors 'none'",
  ];
  return [...rules, ...(appUrl.startsWith('https://') ? ['upgrade-insecure-requests'] : [])].join('; ');
}
