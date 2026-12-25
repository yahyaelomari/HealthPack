import 'server-only';
import * as oidc from 'openid-client';
import { language } from './language';
import type { Session } from './session';
import { settings } from './settings';

/** What the browser keeps, sealed, between leaving for Keycloak and coming back. */
export interface PendingLogin {
  verifier: string;
  state: string;
  nonce: string;
  returnTo: string;
}

const SECONDS_TO_ANSWER = 5;

let found: Promise<oidc.Configuration> | undefined;

/** Keycloak's addresses and keys, asked for once. A failed attempt isn't remembered. */
function keycloak(): Promise<oidc.Configuration> {
  found ??= discover().catch((error: unknown) => {
    found = undefined;
    throw error;
  });
  return found;
}

function discover(): Promise<oidc.Configuration> {
  const { issuer, clientId } = settings();
  return oidc.discovery(new URL(issuer), clientId, undefined, oidc.None(), {
    timeout: SECONDS_TO_ANSWER,
    // Only a local Keycloak is reached without TLS.
    execute: issuer.startsWith('http://') ? [oidc.allowInsecureRequests] : [],
  });
}

function callbackUrl(): string {
  return `${settings().appUrl}/login/callback`;
}

/** With a username, Keycloak's page has it filled in already. */
export async function startLogin(
  returnTo: string,
  username?: string,
): Promise<{ url: URL; pending: PendingLogin }> {
  const pending: PendingLogin = {
    verifier: oidc.randomPKCECodeVerifier(),
    state: oidc.randomState(),
    nonce: oidc.randomNonce(),
    returnTo,
  };
  const url = oidc.buildAuthorizationUrl(await keycloak(), {
    redirect_uri: callbackUrl(),
    scope: 'openid profile',
    code_challenge: await oidc.calculatePKCECodeChallenge(pending.verifier),
    code_challenge_method: 'S256',
    state: pending.state,
    nonce: pending.nonce,
    // Its page speaks the language that this app was told to speak
    ui_locales: await language(),
    ...(username && { login_hint: username }),
  });
  return { url, pending };
}

/** Swaps the code Keycloak sent back for tokens, if the answer belongs to this browser's login. */
export async function finishLogin(search: string, pending: PendingLogin): Promise<Session> {
  const tokens = await oidc.authorizationCodeGrant(await keycloak(), new URL(callbackUrl() + search), {
    pkceCodeVerifier: pending.verifier,
    expectedState: pending.state,
    expectedNonce: pending.nonce,
    idTokenExpected: true,
  });
  return sessionOf(tokens);
}

/** A session with a new access token, or null when Keycloak says the login is over. */
export async function renew(session: Session): Promise<Session | null> {
  try {
    return sessionOf(await oidc.refreshTokenGrant(await keycloak(), session.refreshToken), session);
  } catch (error) {
    if (error instanceof oidc.ResponseBodyError && error.error === 'invalid_grant') {
      return null;
    }
    throw error;
  }
}

/** Where to send the browser so that Keycloak ends its side of the login too. */
export async function logoutUrl(session: Session): Promise<URL> {
  return oidc.buildEndSessionUrl(await keycloak(), {
    id_token_hint: session.idToken,
    post_logout_redirect_uri: `${settings().appUrl}/`,
    ui_locales: await language(),
  });
}

function sessionOf(tokens: oidc.TokenEndpointResponse, previous?: Session): Session {
  const refreshToken = tokens.refresh_token ?? previous?.refreshToken;
  const idToken = tokens.id_token ?? previous?.idToken;
  if (!refreshToken || !idToken) {
    throw new Error('Keycloak answered without a refresh token or an ID token');
  }
  return {
    accessToken: tokens.access_token,
    refreshToken,
    idToken,
    expiresAt: Math.floor(Date.now() / 1000) + (tokens.expires_in ?? 60),
  };
}
