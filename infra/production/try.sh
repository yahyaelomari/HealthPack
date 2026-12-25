#!/usr/bin/env bash
# The whole production setup on this computer, checked from outside like a visitor would see it, then removed. Uses
# ports of its own and no data of the development setup. Called by scripts/production.sh try [keep] [vault] [demo].
set -euo pipefail
cd "$(dirname "$0")"
source ../../quality/images.env
domain=healthpack.test; project=healthpack-try; here=generated/try; failed=0
files=(-f compose.yaml -f try.compose.yaml); keep=""; vault=""; demo=false
for word in "$@"; do case "$word" in keep) keep=1 ;; vault) vault=1 ;; demo) demo=true ;; *) echo "try: what is $word?" >&2; exit 2 ;; esac; done
[[ ! -e "$here" ]] || rm -r "$here"
mkdir -p generated
chmod 700 generated

# Settings as a real server gets them, then the few that differ here
../../scripts/production.sh settings-to "$here" "$domain" nobody@healthpack.test
cat >> "$here/settings" <<END
IMAGES=healthpack
VERSION=local
DEMO=$demo
CLINIC_TIME_ZONE=Europe/Paris
HTTP_PORT=127.0.0.1:18080
HTTPS_PORT=127.0.0.1:18443
KEYCLOAK_ADMIN_PORT=18581
MAILBOX_PORT=18025
CADDY_TLS=tls /certificate/certificate.pem /certificate/key.pem
REALM=./$here/realm
SIGNING=./$here/signing
S3_ENDPOINT=http://storage:9000
S3_ACCESS_KEY=try-storage
S3_SECRET_KEY=try-storage-secret
MAIL_HOST=mail
MAIL_PORT=1025
MAIL_SECURE=false
END
mkdir -p "$here/certificate"; chmod 755 "$here" "$here/certificate"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -days 2 -subj "/CN=$domain" \
  -addext "subjectAltName=DNS:$domain,DNS:id.$domain" -keyout "$here/certificate/key.pem" -out "$here/certificate/certificate.pem" 2>/dev/null
chmod 644 "$here"/certificate/*   # read by the containers' own users, and worth nothing after today

compose() { docker compose -p "$project" "${files[@]}" --env-file "$here/settings" "$@"; }
remove() { compose --profile '*' down -v --remove-orphans -t 5 > /dev/null 2>&1 || true; rm -rf "$here"; }
[[ -n "$keep" ]] || trap remove EXIT

ok() { echo "  ok    $1"; }
bad() { echo "  FAIL  $1"; failed=1; }
refused() { ! "$@"; }
check() { local what="$1"; shift; if "$@" > /dev/null 2>&1; then ok "$what"; else bad "$what"; fi; }

if [[ -n "$vault" ]]; then   # and then the settings lose what only the services need, so they can't start without it
  export COMPOSE_PROJECT_NAME="$project" VAULT_SETTINGS="$here/settings" VAULT_FILES="./$here/vault"
  check "Vault gets the secrets" ./vault/setup.sh
  check "and the settings lose them" ./vault/setup.sh clean-settings <<< COPIED
  files+=(-f vault.compose.yaml)
fi

why() { # the last words of every container that isn't well
  local id name state
  compose ps -a --format '{{.ID}} {{.Service}} {{.State}} {{.Health}}' | grep -vE ' running (healthy)?$' | while read -r id name state; do
    echo "--- $name: $state"
    docker logs "$id" 2>&1 | grep -E 'ERROR|FATAL|Description:|Caused by|Action:|Exception' -A 2 | tail -12 | cut -c1-400 || true
  done
  echo "--- the slowest, because maybe nothing is broken and it only took too long"
  compose logs --no-log-prefix 2>&1 | grep -oE 'Started [A-Za-z]+ in [0-9.]+ seconds' | sort -t' ' -k4 -rn | head -5 || true
}

started=$SECONDS
compose up -d --wait --wait-timeout 420 --quiet-pull > "$here/up.log" 2>&1 || {
  tail -5 "$here/up.log"; why; bad "everything starts"; exit 1; }
ok "everything starts and is healthy ($((SECONDS - started)) s)"

# A visitor: a container that knows only the public names, and trusts the certificate
visit() {
  docker run --rm -i --network "${project}_edge" -v "$PWD/$here/certificate/certificate.pem:/ca.pem:ro,z" --entrypoint sh "$CURL_IMAGE" -s -- "$@"
}
code() { visit "$@" <<< 'curl -s -m 15 -o /dev/null -w "%{http_code}" --cacert /ca.pem "$@"'; }
is() { [[ "$2" == "$1" ]]; }
check "http leads to https" is 308 "$(code "http://$domain/")"
check "the web app answers" is 200 "$(code "https://$domain/health")"
check "Keycloak's administration is not public" is 404 "$(code "https://id.$domain/admin/master/console/")"
check "the main realm is not public" is 404 "$(code "https://id.$domain/realms/master")"
check "the gateway refuses a visitor without a login" is 401 "$(code "https://$domain/api/v1/lab-orders/waiting")"
check "a laboratory reaches its other address too" is 401 "$(code "https://$domain/api/v1/lab-results/hl7" -X POST)"
check "other services can't be reached past the web app" is 404 "$(code "https://$domain/api/v1/patients")"
check "tokens name the public address" is "https://id.$domain/realms/healthpack" \
  "$(visit <<< "curl -s -m 15 --cacert /ca.pem https://id.$domain/realms/healthpack/.well-known/openid-configuration" | jq -r .issuer)"

# Inside: what a service that was broken into could do
check "a service has no way out to the internet" \
  refused docker exec "$project-clinical-service-1" timeout 4 bash -c 'exec 3<>/dev/tcp/1.1.1.1/443'
login() { docker exec "$project-postgres-1" sh -c 'PGPASSWORD="$1" psql -h 127.0.0.1 -U "$2" -d "$3" -Atc "select 1"' sh "$(sed -n "s/^DB_PASSWORD_${1^^}=//p" "$here/settings")" "$1" "$2"; }
check "a service opens its own database" login lab lab
check "a service can't open another one" refused login lab clinical
check "a service can't change its own files" refused docker exec "$project-patient-service-1" touch /app/x
from_vault_only() { # container: it asks Vault, and docker inspect shows none of its secrets
  local all; all=$(docker inspect "$1") && grep -q SPRING_CONFIG_IMPORT=vault: <<< "$all" && ! grep -qE '(AUDIT_KEY|CLIENT_SECRET|DB_PASSWORD)=' <<< "$all"
}
[[ -z "$vault" ]] || check "Docker doesn't know the secrets of a service" from_vault_only "$project-audit-service-1"

# A person: an administrator logs in on the real login page and gets their first page, which passes through the web app,
# Keycloak, the gateway, identity-service and its database
password=$(COMPOSE_ARGUMENTS="-p $project ${files[*]} --env-file $here/settings" ./admin.sh try.admin try.admin@healthpack.test Try Admin 2> "$here/last.log") ||
  { cat "$here/last.log"; bad "the first administrator is made"; }
page=$(visit "$domain" "$password" "$(openssl rand -hex 12)" <<'END'
get() { curl -s -m 20 --cacert /ca.pem -b /tmp/jar -c /tmp/jar -L "$@"; }
form() { grep -o 'action="[^"]*"' | head -1 | cut -d'"' -f2 | sed 's/&amp;/\&/g'; }
login=$(get "https://$1/login" | form)
choose=$(get --data-urlencode username=try.admin --data-urlencode "password=$2" "$login" | form)
get -d "password-new=$3" -d "password-confirm=$3" "$choose" -w '\nat %{url_effective} %{http_code}\n'
END
) || true
check "the first administrator logs in and has to choose a password" grep -q "at https://$domain/patients 200" <<< "$page"
# The web app writes the role into the page only after identity-service named it, and in every language alike
check "and gets a page that needs the gateway and a service" grep -q 'data-role="admin"' <<< "$page"

# The administration of Keycloak, like through an SSH tunnel: everything has to stay at that end of it
tunnel=http://localhost:18581
check "Keycloak's administration opens through a tunnel" grep -q "\"authServerUrl\": \"$tunnel\"" <<< "$(curl -s -m 15 -L "$tunnel/admin/")"
check "and so does its login page" grep -q "action=\"$tunnel/realms/master/" <<< "$(curl -s -m 15 "$tunnel/realms/master/protocol/openid-connect/auth?client_id=security-admin-console&response_type=code&scope=openid&redirect_uri=$tunnel/admin/master/console/&code_challenge_method=S256&code_challenge=$(openssl rand -hex 32)")"

# Without Grafana nothing may try to report to it: that would fill every log with errors
check "no service looks for the Grafana that isn't there" refused grep -qE 'observability:4318|UnknownHostException: observability' <(compose logs --no-log-prefix 2>&1)

docker stats --no-stream --format '{{.MemUsage}}' $(compose ps -q) | awk '{print $1}' | sed 's/GiB/ 1024/;s/MiB/ 1/;s/KiB/ 0.001/' |
  awk '{sum += $1 * $2} END {printf "  memory in use: %.1f GB\n", sum / 1024}'
[[ -z "$keep" ]] || echo "  still running: docker compose -p $project down -v removes it, and then rm -r infra/production/$here its passwords"
exit $failed
