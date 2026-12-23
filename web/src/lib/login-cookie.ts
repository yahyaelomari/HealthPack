import 'server-only';
import { cookieName } from './session';

/** How long someone may take on Keycloak's page, the same as accessCodeLifespanLogin in the realm. */
export const LOGIN_COOKIE_SECONDS = 30 * 60;

export function loginCookie(): string {
  return cookieName('healthpack-login');
}
