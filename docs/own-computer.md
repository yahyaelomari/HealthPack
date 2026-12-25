# HealthPack online from your own computer

For showing it to people without paying for a server: the whole system runs on your computer, and [Tailscale Funnel](https://tailscale.com/kb/1223/funnel) gives it a public address with HTTPS. It is a demo with invented patients and public logins. It is online only while you want it to be: nothing starts by itself with the computer.

You need Linux, Docker, `jq`, 9 GB of free memory and about 15 GB of disk.

## Once

1. [Install Tailscale](https://tailscale.com/download) and log in: `sudo tailscale up`. The free plan is enough.
2. Let your own user control it: `sudo tailscale set --operator=$USER`.
3. Turn on **HTTPS Certificates** on [Tailscale's DNS page](https://login.tailscale.com/admin/dns).
4. The first `start` shows a link where you allow Funnel for this computer.

The computer's name in Tailscale becomes the address: `https://<computer>.<your network>.ts.net`. Everybody can look up that name, so choose one that says nothing private.

## Every time

```bash
scripts/computer.sh start     # a few minutes. The first time longer, because it downloads everything
scripts/computer.sh status    # can visitors reach it?
scripts/computer.sh stop      # closes it and stops everything
scripts/computer.sh remove    # also deletes its data and passwords
```

`start` always begins with fresh invented patients, so what visitors wrote before is gone. It looks for newer images each time and downloads only what changed.

A visitor first sees a page with the three logins and their password, and chooses whether to be the doctor, the patient or the pharmacist.

For the time when it is off, there is the [preview](preview.md).

## How it is built

| Address | What answers |
|---|---|
| `https://<name>` | The web app and the APIs |
| `https://<name>:8443` | Keycloak, for the login |
| `https://<name>:10000` | The documents, only with a signed link |

- Funnel opens these three ports and no others. Each one leads to Caddy, which listens only on this computer. Databases, brokers and administration pages can't be reached from the internet.
- Your router stays closed: Tailscale connects from the inside to the outside.
- The three programs that keep the site open belong to your session (`systemctl --user status 'healthpack-visitors-*'`). They end with the computer, and so does the site.
- The passwords inside are made on the first `start`, and are in `infra/production/generated/computer`, which git ignores.
- What strangers can and can't do is the same as on a server: see [free-server.md](free-server.md#what-strangers-can-and-cant-do).

## If something doesn't work

- **"needs 9 GB of free memory":** close something big, such as an IDE or a game.
- **"can't be reached from the internet":** a new name can take ten minutes until all name servers know it. Try `status` again.
- **"couldn't get all of them":** the download failed twice, mostly because of a slow name server. It goes on with the images from last time.
- **Anything else:** `infra/production/generated/computer/start.log`.
