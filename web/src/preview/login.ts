import type { Session } from '@/lib/session';
import { PEOPLE } from './people';

const HOURS = 10;
const PREFIX = 'preview:';

/** A login without Keycloak. The session is encrypted like a real one, so nobody can make their own. */
export function previewSession(username: string | null): Session | null {
  const person = PEOPLE.find((one) => one.username === username);
  return person
    ? {
        accessToken: PREFIX + person.username,
        refreshToken: 'none',
        idToken: 'none',
        expiresAt: Math.floor(Date.now() / 1000) + HOURS * 60 * 60,
      }
    : null;
}

export const personIn = (session: Session | null) => session?.accessToken.replace(PREFIX, '') ?? '';
