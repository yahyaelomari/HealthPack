# Running HealthPack on a server

One server, one Compose file, HTTPS by itself. `infra/production/` holds the setup and `scripts/production.sh` runs it.

> No server runs it yet. `scripts/images.sh` and then `scripts/production.sh try` start the same files on your own computer, check them from outside and remove them again. That takes about seven minutes and 8 GB of free memory.

To show it to people without paying for a server or a domain, with invented patients: [own-computer.md](own-computer.md) or [free-server.md](free-server.md).

## What you need

- A Linux server with 16 GB of memory, Docker, and ports 80 and 443 open. Nothing else is open except SSH.
- A domain with two DNS records that point to the server: `clinic.example` and `id.clinic.example`.
- A storage for the documents that speaks S3, and an account that sends emails.
- A second storage for the backups, best from another company than the server.
- Images of the version you want. CI publishes them from `main` to `ghcr.io`.

## Steps

```bash
scripts/production.sh settings clinic.example you@clinic.example   # invents every password
nano infra/production/generated/settings                           # fill in S3_*, MAIL_* and BACKUP_*
scripts/production.sh up latest                                    # waits until everything is healthy
scripts/production.sh admin sam sam@clinic.example Sam Lee         # makes you the first administrator, and says your password
```

The password works once, and each of these two places asks for a new one:

- **HealthPack** at `https://clinic.example`, as an administrator of the clinic.
- **Keycloak's administration pages**, where the other people get their logins. They aren't public, so open them through SSH:

```bash
ssh -L 8580:127.0.0.1:8580 you@clinic.example      # then http://localhost:8580/admin on your own computer
```

When you are in, delete `first-admin`: in the realm `master`, under Users. It was only there to make you.

Two files must also exist somewhere else than on the server, for example in a password manager: `settings`, and `backup-private.asc`. Without `AUDIT_KEY` from the settings, nobody can verify the audit log anymore. Take the second one off the server completely.

An update is the same `up` with a new version, `latest` or the commit that it was built from. When everything is healthy, `up` writes that commit into `settings`, so a restart or a restore never brings another version by accident. It also says which version ran before. To go back, run `up` with that one; a database change that came with the new version stays, so migrations only add.

## Watching it

Write `OBSERVABILITY=true` in `settings`, and run `scripts/production.sh up <version>` again.

This starts Grafana with the dashboard and the alerts of [observability.md](observability.md). The alerts go to the address from `settings`. It takes 2 GB of memory and is optional, but without it nobody hears that something is wrong. To look at it, open the same kind of SSH tunnel to port 3000 and log in as `admin` with `GRAFANA_ADMIN_PASSWORD`.

It runs on the server that it watches, so it can't say that the whole server is down. A free service that asks `https://clinic.example/health` every minute from outside covers that.

## Backups

```bash
scripts/production.sh backup                                     # one encrypted file, here and in the storage
scripts/production.sh check-backup <file> backup-private.asc     # restores it into a throwaway database and reads every table
scripts/production.sh restore <file> backup-private.asc          # replaces the databases of the server with it
```

Run the first one every night, from `crontab -e`, and look at the second one once a month, on your own computer:

```
MAILTO=you@clinic.example
15 2 * * * cd /opt/healthpack && scripts/production.sh backup > /dev/null
```

- **One moment for everything.** A backup is a copy of the whole PostgreSQL server (`pg_basebackup`), not a dump of each database. Dumps are seconds apart, and one could hold a visit whose patient is missing in another.
- **The server can't read its own backups.** It has the key that encrypts, and you keep the one that decrypts. Somebody who breaks into the server doesn't get last year's data too. Give the storage login the right to add files but not to delete them, and let a rule of the storage remove them after 30 days.
- **A backup nobody has restored is only a hope.** `scripts/production.sh try-backup` takes one, deletes patients, drops a database, restores and compares. CI does it with every change.
- **What is lost:** everything since the last night. Going back to any minute would take continuous archiving of PostgreSQL's log (`pgBackRest`), the next step for a real clinic.
- **What isn't in it:** the documents, which are in their own storage (turn on versioning there), and what Kafka and RabbitMQ hold. The services' databases are the truth. Only the audit log knows more after a restore: Kafka keeps the facts of the last 7 days, and audit-service reads them all again. So it still says what happened in the lost hours.
- **A restore can be undone.** What was there before stays in a volume of its own, with the time of the restore in its name.

On a new server: put `settings` and the `realm` folder into `infra/production/generated/`, run `infra/production/vault/setup.sh` if you use Vault, then `up`, then `restore`.

## How it is protected

| | |
|---|---|
| From outside | Only Caddy. The web app, the login pages, and three paths of the gateway: live chat, the laboratories' results, and Stripe's messages |
| Between services | gRPC only with a service token, as everywhere ([ADR 4](adr/0004-service-tokens.md)) |
| Out to the internet | Only the services that need it: mail, storage, payments, the assistant. The others are on a network without a way out |
| Databases | A login for each service, which opens its own database and no other |
| Containers | No root, no writable files except `/tmp`, no extra rights, a memory limit |
| Passwords | Made on the server, in one file that only you can read. None of the known ones from development is used, and the demo users aren't there |
| Documents | Signed with a key that `settings` makes. The clinic vouches for itself, so a PDF reader shows the owner as unknown. A certificate from an authority goes into `generated/signing/clinic.p12`, and its password into the settings |
| Logins | At least 12 characters, and a pause after five wrong ones. They are only ever typed on the login page: no program can trade a name and a password for a token. Keycloak keeps the login events for 30 days |

## Known limits

- Keycloak reads the file with roles and settings only once, on its first start. When a new version brings a change to them, make the same change on its administration pages. The look and the languages of the login page are such a change: in the realm settings, choose the login theme `healthpack`, and turn on internationalization with Arabic (the default), French and English.
- One server: when it is down, HealthPack is down. The services can run as several copies ([measured](load-tests.md) with five of them), but Kafka, PostgreSQL and RabbitMQ run once here.
- The settings file holds the passwords in plain text. With [Vault](vault.md), which is optional, each service gets its own secrets from there, and only what PostgreSQL, RabbitMQ, Keycloak, the web app, Grafana and the backups need stays in the file.
