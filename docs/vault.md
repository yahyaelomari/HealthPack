# Secrets from Vault

HashiCorp Vault is a safe for passwords. It gives a secret only to someone who proves who they are, and only the secrets that are theirs. On a server that uses it, no service has a password in an environment variable. [ADR 20](adr/0020-secrets-from-vault.md) says why, and what it costs. It is optional: without it, [deployment.md](deployment.md) works as it stands there, and in development there is no Vault at all.

```mermaid
sequenceDiagram
    participant FILE as its secret ID, a file
    participant PAT as patient-service
    participant VAULT as Vault
    participant DB as PostgreSQL
    PAT->>FILE: reads it
    PAT->>VAULT: I am patient-service, and this is my secret ID
    VAULT->>PAT: a token for one minute
    PAT->>VAULT: healthpack/patient-service?
    VAULT->>PAT: DB_PASSWORD, SERVICE_CLIENT_SECRET
    PAT->>VAULT: healthpack/audit-service?
    VAULT->>PAT: 403
    PAT->>DB: logs in
```

This happens once, before the service starts its work. `infra/production/vault.compose.yaml` says which service needs which secret. If one is missing, or Vault doesn't give an answer, the service stops at once and its log says what to do. It never goes on with the passwords for development.

## First start

After `scripts/production.sh settings`, and before the first `up`:

```bash
infra/production/vault/setup.sh                   # starts Vault, opens it, and copies the secrets into it
scripts/production.sh up latest                   # uses Vault as soon as generated/vault exists
infra/production/vault/setup.sh clean-settings    # then takes out of the settings what only the services need
```

1. **Take `generated/vault/owner-key` off the server** and keep it with the copy of the settings. It opens Vault and may change everything in it. Without it, nobody opens Vault after a restart.
2. Keep your copy of the settings complete. Vault isn't in the backups: on a new server, `setup.sh` fills a new one from that copy.

`setup.sh` can run again at any time, for example when a service needs a new secret. It adds what is missing and never replaces what Vault has.

## After a restart

Vault is sealed when it starts: it has its data, but not the key to read it. Open it from your own computer, and the key never touches the server's disk:

```bash
ssh you@clinic.example VAULT_KEY=/dev/stdin /opt/healthpack/infra/production/vault/setup.sh unseal < owner-key
```

Services that started too early try again by themselves, at least once a minute. Services that were still running didn't notice anything.

## Changing a secret

```bash
VAULT_KEY=~/owner-key infra/production/vault/setup.sh change STRIPE_API_KEY    # asks for the new value
scripts/production.sh compose restart billing-service                          # it reads its secrets when it starts
```

It is written for every service that uses it, and the command says which ones to restart. Change it in your copy of the settings too. A password that something else checks has to change there first: a database password in PostgreSQL (`ALTER ROLE`), `RABBITMQ_PASSWORD` in RabbitMQ, `SERVICE_CLIENT_SECRET` in Keycloak. `AUDIT_KEY` can't be changed: the whole log would look forged.

If someone may have seen the secret ID of a service, delete its file in `generated/vault/<service>/` and run `setup.sh`. The old one stops working and the service gets a new one.

## What it doesn't solve

- **Root on the server still gets everything:** the secret IDs are files there, and a running service has its secrets in memory.
- PostgreSQL, RabbitMQ and Keycloak need their own passwords at their first start. Those stay in the settings file, and so do the ones of the web app, Grafana and the backups. That includes the database passwords of the services, because PostgreSQL has to know them too.
- The password of a service is the same for years, unless you change it.
- Vault runs once here. When it is down, no service can start, but those that run go on.

`infra/production/vault/try.sh` proves all of this on your own computer in about a minute, and removes it again. `scripts/production.sh try vault` starts the whole system with it.
