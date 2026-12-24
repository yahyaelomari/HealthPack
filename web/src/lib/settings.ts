import 'server-only';

export interface Settings {
  /** Where browsers reach this app. Redirects are built from it, never from the request's Host header. */
  appUrl: string;
  gatewayUrl: string;
  /** Where browsers open the live connection of the chat: the gateway, seen from outside. */
  chatUrl: string;
  issuer: string;
  clientId: string;
  sessionSecret: string;
  /** The same setting as the services have: appointments are shown on the clinic's clock. */
  clinicTimeZone: string;
  /** Invented people, and logins that everybody knows. Every page then says so. */
  demo: boolean;
}

const SHORTEST_SECRET = 32;

/** Read when a request needs them and not at build time, so one image runs in every environment. */
export function settings(): Settings {
  // Known to everyone, so it only works in development. Anywhere else a real one has to be set.
  const fallback = process.env.NODE_ENV === 'development' ? 'local-development-only-known-to-everyone' : '';
  const sessionSecret = process.env.SESSION_SECRET ?? fallback;
  if (sessionSecret.length < SHORTEST_SECRET) {
    throw new Error(`SESSION_SECRET must be set, with at least ${SHORTEST_SECRET} characters`);
  }
  return {
    appUrl: withoutSlash(process.env.APP_URL ?? 'http://localhost:3030'),
    gatewayUrl: withoutSlash(process.env.GATEWAY_URL ?? 'http://localhost:8500'),
    chatUrl: process.env.CHAT_URL ?? 'ws://localhost:8500/ws/chat',
    issuer: withoutSlash(process.env.KEYCLOAK_ISSUER_URI ?? 'http://localhost:8580/realms/healthpack'),
    clientId: process.env.KEYCLOAK_CLIENT_ID ?? 'healthpack-web',
    sessionSecret,
    clinicTimeZone: process.env.CLINIC_TIME_ZONE ?? 'UTC',
    demo: process.env.DEMO === 'true',
  };
}

function withoutSlash(url: string): string {
  return url.replace(/\/$/, '');
}
