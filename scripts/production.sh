#!/usr/bin/env bash
# HealthPack on a server. docs/deployment.md explains each step.
#
#   scripts/production.sh settings <domain> <your email>   writes the settings and invents every password
#   scripts/production.sh up <version>                     starts or updates it. <version> is a tag of the images
#   scripts/production.sh admin <login> <email> <first name> <last name>   makes the first administrator
#   scripts/production.sh demo                             invented people and public logins, or everything back to them
#   scripts/production.sh compose <...>                    any docker compose command for it, such as: logs -f web
#   scripts/production.sh backup                           one encrypted copy of every database, here and in the storage
#   scripts/production.sh check-backup <file> <key>        restores it into a throwaway database and looks inside
#   scripts/production.sh restore <file> <key>             replaces the databases of this server with it
#   scripts/production.sh try [keep] [vault] [demo]        runs all of it here, with images from scripts/images.sh,
#                                                          checks it and removes it again
#   scripts/production.sh try-backup                       takes a backup here, destroys data, and restores it
set -euo pipefail
caller="$PWD"
from_caller() { [[ "$1" == /* ]] && echo "$1" || echo "$caller/$1"; }   # a path as it was typed, before the cd below
cd "$(dirname "$0")/../infra/production"
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
SERVICES=(identity patient scheduling clinical lab pharmacy billing terminology document notification audit chat ai)

secret() { openssl rand -hex 24; }

# The realm for development, without its demo users, its known passwords and its addresses
write_realm() { # domain, folder, secret of the services, secret of the laboratory
  mkdir -p "$2"
  SERVICES_SECRET="$3" LABORATORY_SECRET="$4" jq --arg app "https://$1" '
    .users |= map(select(.serviceAccountClientId))
    | .bruteForceProtected = true | .failureFactor = 5
    | .passwordPolicy = "length(12) and notUsername and notEmail"
    | .eventsEnabled = true | .eventsExpiration = 2592000
    | .clients |= map(
        .directAccessGrantsEnabled = false   # a password is only ever typed on the login page
        | if .clientId == "healthpack-services" then .secret = env.SERVICES_SECRET
        elif .clientId == "healthpack-laboratory" then .secret = env.LABORATORY_SECRET
        elif .clientId == "healthpack-web" then
          .baseUrl = $app + "/" | .redirectUris = [$app + "/login/callback"] | .webOrigins = [$app]
          | .attributes["post.logout.redirect.uris"] = $app + "/"
        else . end)' ../keycloak/healthpack-realm.json > "$2/healthpack-realm.json"
  chmod 644 "$2/healthpack-realm.json"   # Keycloak runs as another user. The folder above is closed
}

write_settings() { # domain, email, folder
  local domain="$1" email="$2" to="$3" services laboratory name
  services=$(secret); laboratory=$(secret)
  umask 077; mkdir -p "$to/signing"
  cat > "$to/settings" <<END
# Written by scripts/production.sh. Holds every password: keep a copy in a safe place, and never in git.
DOMAIN=$domain
CONTACT=$email

# To fill in: what stands at the top of every document
CLINIC_NAME="HealthPack Clinic"
CLINIC_ADDRESS="1 Example Street, 75000 Paris"
CLINIC_PHONE="+33 1 00 00 00 00"
CLINIC_TIME_ZONE=$(cat /etc/timezone 2>/dev/null || timedatectl show -p Timezone --value 2>/dev/null || echo UTC)
IMAGES=ghcr.io/yahyaelomari/healthpack
VERSION=latest

# To fill in: where the documents are kept. Any storage that speaks S3
S3_ENDPOINT=
S3_REGION=us-east-1
S3_BUCKET=healthpack-documents
S3_ACCESS_KEY=
S3_SECRET_KEY=

# To fill in: who sends the emails
MAIL_HOST=
MAIL_PORT=587
MAIL_USERNAME=
MAIL_PASSWORD=
MAIL_FROM=no-reply@$domain

# To fill in: where the backups go. Another provider than the server's, with a login that may add files but not delete
BACKUP_ENDPOINT=
BACKUP_REGION=us-east-1
BACKUP_BUCKET=
BACKUP_ACCESS_KEY=
BACKUP_SECRET_KEY=

# Optional: true starts Grafana, which keeps an eye on everything and sends its alerts to CONTACT. Takes 2 GB of memory
OBSERVABILITY=false

# Optional: true makes this a demo with invented people, whose logins everybody may know (docs/free-server.md). Never on
# a server for real patients
DEMO=false

# Optional: paying online. docs/billing.md says what to set up in Stripe
STRIPE_API_KEY=
STRIPE_WEBHOOK_SECRET=

# Optional: the assistant. With real patients, only after a contract with both companies (docs/ai-assistant.md)
ANTHROPIC_API_KEY=
VOYAGE_API_KEY=

# Optional: text messages
TWILIO_ACCOUNT_SID=
TWILIO_AUTH_TOKEN=
TWILIO_FROM=

# Invented here
SERVICE_CLIENT_SECRET=$services
LABORATORY_CLIENT_SECRET=$laboratory
SESSION_SECRET=$(secret)
# Never change these three. With another audit key the whole log looks forged, with other push keys every browser has to
# subscribe again, and the signing password opens signing/clinic.p12
AUDIT_KEY=$(secret)
$(../../scripts/vapid-keys.sh)
$(../../scripts/signing-key.sh "$to/signing/clinic.p12" | grep PDF_SIGNING_PASSWORD)
KEYCLOAK_ADMIN_PASSWORD=$(secret)
GRAFANA_ADMIN_PASSWORD=$(secret)
RABBITMQ_PASSWORD=$(secret)
POSTGRES_PASSWORD=$(secret)
DB_PASSWORD_KEYCLOAK=$(secret)
END
  for name in "${SERVICES[@]}"; do echo "DB_PASSWORD_${name^^}=$(secret)" >> "$to/settings"; done
  write_realm "$domain" "$to/realm" "$services" "$laboratory"
  chmod 755 "$to/realm" "$to/signing"; chmod 644 "$to/signing/clinic.p12"   # for the containers' users. $to is closed
  ./backup.sh keys "$to"
}

# Vault is used as soon as vault/setup.sh has run: docs/vault.md
compose_arguments="-f compose.yaml"; [[ ! -d generated/vault ]] || compose_arguments+=" -f vault.compose.yaml"
if grep -qs '^DEMO=true' generated/settings; then compose_arguments+=" -f demo.compose.yaml"; fi
compose_arguments+=" --env-file generated/settings"
if grep -qs '^OBSERVABILITY=true' generated/settings; then compose_arguments+=" --profile observability"; fi
# shellcheck disable=SC2086   # these are several arguments
compose() { docker compose $compose_arguments "$@"; }

setting() { sed -n "s/^$1=//p" generated/settings | tail -1; }
commit_of() { # a tag of the images. "latest" is another version tomorrow, so what runs is always named by its commit
  local image commit
  image="$(setting IMAGES)/edge-gateway:$1"
  docker pull -q "$image" > /dev/null || return
  commit=$(docker image inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$image")
  echo "${commit:-$1}"
}

case "${1:-}" in
  settings)
    domain="${2:?usage: scripts/production.sh settings <domain> <your email>}"; email="${3:?your email is missing}"
    [[ ! -e generated/settings ]] || { echo "production: infra/production/generated/settings exists already" >&2; exit 1; }
    write_settings "$domain" "$email" generated
    echo "Wrote infra/production/generated/settings. Fill in S3_*, MAIL_* and BACKUP_*."
    echo "Move infra/production/generated/backup-private.asc away from this server: only it can read a backup."
    echo "Then: scripts/production.sh up latest" ;;
  up)
    [[ -n "${2:-}" ]] || { echo "usage: scripts/production.sh up <version>" >&2; exit 2; }
    needed='S3_ENDPOINT|S3_ACCESS_KEY|S3_SECRET_KEY'; [[ "$(setting DEMO)" == true ]] || needed+='|MAIL_HOST'
    empty=$(grep -E "^($needed)=\$" generated/settings || true)
    [[ -z "$empty" ]] || { echo "production: still empty in generated/settings:" $empty >&2; exit 1; }
    before=$(setting VERSION); VERSION=$(commit_of "$2"); export VERSION
    compose pull -q
    compose up -d --remove-orphans --wait --wait-timeout 600
    # Only now, when it works. A restore and every other command go by this
    sed -i "s/^VERSION=.*/VERSION=$VERSION/" generated/settings
    compose ps
    echo "Version $VERSION runs now, and before it was $before" ;;
  admin)
    password=$(COMPOSE_ARGUMENTS="$compose_arguments" ./admin.sh "${@:2}")
    echo "$2 can log in at https://$(setting DOMAIN) and on Keycloak's own pages. The first password is $password"
    echo "Each of the two asks for a new one. Then delete first-admin: docs/deployment.md says where" ;;
  demo)
    [[ "$(setting DEMO)" == true ]] ||
      { echo "production: a demo throws everything away. If this server is only for that, write DEMO=true in generated/settings and run up again" >&2; exit 1; }
    COMPOSE_ARGUMENTS="$compose_arguments" ./demo.sh
    echo "https://$(setting DOMAIN) is ready for pat.jones (a patient), dr.doe (a doctor) and sam.lee (a pharmacist)."
    echo "Their password is healthpack-demo" ;;
  compose) shift; compose "$@" ;;
  backup) COMPOSE_ARGUMENTS="$compose_arguments" ./backup.sh take generated ;;
  check-backup) ./backup.sh check "$(from_caller "${2:?which file?}")" "$(from_caller "${3:?the private key is missing}")" ;;
  restore) COMPOSE_ARGUMENTS="$compose_arguments" \
    ./backup.sh restore "$(from_caller "${2:?which file?}")" "$(from_caller "${3:?the private key is missing}")" ;;
  settings-to) write_settings "$3" "$4" "$2" ;;   # for try.sh, which must not touch the real ones
  try-backup) exec ./try-backup.sh ;;
  try) shift; exec ./try.sh "$@" ;;
  *) sed -n 2,14p ../../scripts/production.sh; exit 2 ;;
esac
