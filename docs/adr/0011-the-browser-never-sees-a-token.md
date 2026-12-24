# 11. The browser never sees a token

**Context.** The web app needs an access token for every call to the gateway. The usual single-page app keeps it in the browser, in JavaScript's reach. One injected script, for example through a compromised package, can then copy it and read a patient's record from anywhere until it expires.

**Decision.** The Next.js server is the only one that handles tokens. It logs people in at Keycloak (authorization code flow with PKCE), encrypts the three tokens into http-only cookies, and adds the access token when it calls the gateway. `src/proxy.ts` runs before every page and renews a token that is about to end.

The session lives in the cookie and not in Redis, so any copy of the app can answer any request without asking another system first.

**Consequences.**
- A script in the page can act as the user while the page is open, but can't take the login away with it. The content security policy only runs scripts the server marked for that one answer.
- Browsers don't call the gateway's API, so it needs no CORS rules and stays off the internet. Three paths are the exception: the live chat, which opens with a ticket instead of a token ([ADR 15](0015-chat-login-with-a-ticket.md)), and the ones for the laboratories and for Stripe.
- Three tokens are bigger than one cookie may be. They are split over several, and every request to the app carries 4 to 5 KB of them.
- A stolen cookie can't be revoked here. It dies when the login does: logging out ends the login at Keycloak, after which the token in the cookie lives for at most 5 minutes and can't be renewed.
- Every copy of the app needs the same `SESSION_SECRET`. Changing it logs everyone out.
- Forms are safe from other sites because the cookies are `SameSite=Lax` and Next.js compares the origin of every form.
