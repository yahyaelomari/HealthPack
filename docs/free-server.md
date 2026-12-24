# HealthPack online for free, as a demo

For showing it to people. All patients are invented, everybody may log in, and every night it starts over. It takes Google Cloud's trial: 300 dollars of credit that must be used within 90 days. For a real clinic, see [deployment.md](deployment.md).

> In some countries Google first asks for a deposit of about 30 dollars, which it pays back. Without a card or a deposit, your own computer can do the same: [own-computer.md](own-computer.md).

> Nobody has followed these steps on a real server yet. The same files run on our own computers and in CI.

| What | Where | Free |
|---|---|---|
| Server with 4 cores and 16 GB | Google Cloud | The credit lasts about 12 weeks |
| Address with HTTPS | [sslip.io](https://sslip.io) and Let's Encrypt | Always |
| Storage for the documents | Cloudflare R2 | [Up to 10 GB](https://developers.cloudflare.com/r2/pricing/) |

**The 90 days begin when you sign up and can't be paused.** So do it when you need it, not before.

## 1. The server

1. Sign up at [cloud.google.com/free](https://cloud.google.com/free). It asks for a card, to see that you are a person. [Nothing is charged](https://docs.cloud.google.com/free/docs/free-cloud-features) as long as you don't upgrade the account. At the end everything stops by itself.
2. Compute Engine → Create instance:
   - **Region:** `europe-west1` (Belgium) is close to visitors in Europe and Morocco. `us-central1` (Iowa) is a bit cheaper.
   - **Machine:** `e2-standard-4`. With 4 cores the start takes three to four minutes. We haven't tried 2, which would cost less: probably too slow.
   - **Disk:** Ubuntu 24.04 LTS for x86/64, 50 GB.
   - **Firewall:** allow HTTP and HTTPS.
3. VPC network → IP addresses → make the server's external address **static**. Otherwise it changes when the server restarts, and the address of the site with it.

The address of the site is that number with dashes: for `203.0.113.7` it is `203-0-113-7.sslip.io`. There is nothing to register.

## 2. The storage

In Cloudflare, under R2: create a bucket `healthpack-documents`, and an API token of the kind "Object Read & Write" for it. The token shows an access key, a secret key and an address like `https://<account>.r2.cloudflarestorage.com`.

## 3. Start it

Open the server with the SSH button, then:

```bash
sudo apt-get update && sudo apt-get install -y git jq gnupg
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER"          # then close the window and open it again
git clone https://github.com/yahyaelomari/HealthPack.git && cd HealthPack
scripts/production.sh settings 203-0-113-7.sslip.io you@example.com
nano infra/production/generated/settings
```

Change these lines and leave the others as they are:

```
CLINIC_TIME_ZONE=Europe/Paris
S3_ENDPOINT=https://<account>.r2.cloudflarestorage.com
S3_REGION=auto
S3_ACCESS_KEY=<access key>
S3_SECRET_KEY=<secret key>
DEMO=true
```

```bash
scripts/production.sh up latest
scripts/production.sh admin sam sam@example.com Sam Lee     # your own login, as an administrator. Its password is secret
scripts/production.sh demo                                  # the invented people and the public logins
```

Then let it start over every night. `crontab -e`, and add:

```
30 3 * * * cd ~/HealthPack && scripts/production.sh demo > demo.log 2>&1
```

## 4. What visitors see

The first page shows these logins and their password. Whoever chooses one only has to type the password:

| Login | Password | Who it is |
|---|---|---|
| `dr.doe` | `healthpack-demo` | A doctor, with today's appointments |
| `pat.jones` | `healthpack-demo` | A patient with a year of visits, results and prescriptions |
| `sam.lee` | `healthpack-demo` | A pharmacist who hands out drugs |

Two of them side by side show the most, one in a private window: write to each other in the chat as `dr.doe` and `pat.jones`.

## What strangers can and can't do

- **They can write**, and others see it until the night. Every page says so. If something bad stands there, run `demo` by hand. It takes a few minutes, in which the site is down.
- **They can't change the logins.** Keycloak normally lets everybody change their own password. In a demo this is off, also for your own login: change that one on Keycloak's administration pages ([deployment.md](deployment.md#steps)).
- **They can't block the logins.** A clinic's server refuses a login for a while after five wrong passwords. In a demo this is off, also for your own login, so keep the long password that `admin` prints.
- **They can't send emails or text messages** through it. All of them end in a mailbox on the server: `gcloud compute ssh <server> -- -L 8025:127.0.0.1:8025`, then `http://localhost:8025`.
- **They would spend your money** if you set `ANTHROPIC_API_KEY`. Leave it empty, and the assistant says that it isn't available. Or set a low monthly limit at Anthropic first.
- `demo` refuses to run on a server that has patients it didn't bring itself.

## When the 90 days are over

There is nothing to save. Do the same on another server, and change the address where you published it.

## If something doesn't work

- **`up` ends with an error:** `scripts/production.sh compose ps` says which service isn't healthy, and `scripts/production.sh compose logs <service>` says why.
- **The browser warns about the certificate:** `scripts/production.sh compose logs caddy`. Let's Encrypt has to reach the server on port 80, so look at the firewall first.
- **No PDF appears:** `scripts/production.sh compose logs document-service`. Mostly the region isn't `auto`, or the token isn't allowed to write to the bucket.
