# 4. Services show a token of their own

**Context.** The gRPC ports answer questions about any patient. Being on the internal network should not be enough to ask.

**Decision.** Services log in to Keycloak with client credentials and send that token with each gRPC call. gRPC servers accept only the SERVICE role. A person's token is refused, even an administrator's.

**Consequences.**
- A leaked user token is useless on the internal ports.
- Tokens are cached until they expire, so Keycloak is asked once per few minutes and not per call.
- All services share one client for now. A client per service would show which one is calling.
- A real deployment must set `SERVICE_CLIENT_SECRET`: the default in the repository is for local use.

**Not chosen.** Mutual TLS: stronger, but it needs certificates issued and rotated for every service. It can be added underneath without changing the code.
