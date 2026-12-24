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
  /** No services behind it: src/preview answers in their place, with invented people. */
  preview: boolean;
  /** Where the real system is when it is on. The preview sends its visitors there. */
  realSiteUrl: string;
  /** Whom to ask for the real system. Not in the repository, because it is public. */
  contact: { url: string; phones: string[] };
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
    preview: process.env.PREVIEW === 'true',
    realSiteUrl: withoutSlash(process.env.REAL_SITE_URL ?? ''),
    contact: {
      url: process.env.CONTACT_URL ?? '',
      phones: (process.env.CONTACT_PHONES ?? '').split(',').flatMap((phone) => phone.trim() || []),
    },
  };
}

function withoutSlash(url: string): string {
  return url.replace(/\/$/, '');
}
