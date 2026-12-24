# 20. A service gets its secrets by proving who it is

**Context.** On the server, one file holds every password, and Docker hands them to the services as environment variables. Whoever reads that file, or may run `docker inspect`, has everything. Every service was also given secrets that it never uses: a stolen gateway would have known the password of RabbitMQ.

**Decision.** A server can run HashiCorp Vault. Each service logs in with its own identity (an AppRole) when it starts, and reads one path: its own. A policy for each service refuses every other path. A secret that two services need is written to both paths, so no path is shared.

- **Off unless wanted.** One environment variable, `SPRING_CONFIG_IMPORT=vault://...`, turns it on. Development and tests don't know that Vault exists.
- **The names stay.** A secret in Vault is called like the environment variable that it replaces. No `application.properties` changed.
- **It never falls back.** Each `application.properties` has passwords for development that everyone can read on GitHub. If Vault can't be reached, is sealed or refuses, the service doesn't start. The same goes for a secret that is missing in Vault: Spring Cloud Vault only logs that, so `healthpack-common` compares with the list of names that the service needs.
- **Once, at the start.** The login lasts a minute, and nothing renews it. A running service doesn't notice whether Vault is up.
- **One key opens Vault,** because one person runs the server. Vault can split it among several people, so that no one can open it alone. A clinic with a team should do that.
- **No root token.** The setup uses it to create the owner's login, and then revokes it.

**Consequences.**
- One more thing has to be up when a service starts.
- Vault is sealed after each restart, also at three in the morning. Until the owner opens it, no service can start. A cloud's key service could open it automatically, but this server has none.
- The secret ID that a service logs in with is itself a secret, in a file on the server. Root still gets everything. What improved: the file opens the path of one service, it can be made worthless in a second, and Stripe's key isn't in plain text in any file anymore.
- PostgreSQL, RabbitMQ, Keycloak, Grafana and the web app can't ask Vault. Their passwords stay in the settings file.
- Inside the server, secrets travel to the services without TLS, like everything else on that network.
- Vault's licence (BUSL) allows this use, but it isn't open source. OpenBao is, and has the same API.

**Not chosen.** Vault can make a database login for each service that works for an hour. A stolen password would then be worthless soon, and nobody would have to change one. But every service would have to change its connections while it runs, and PostgreSQL would depend on Vault all the time instead of once. That is the next step, not the first.
