#!/usr/bin/env bash
# Vault with the real setup.sh and vault.compose.yaml, on a network of its own, looked at like a service would. Takes
# less than a minute, touches nothing of a real server, and removes everything again.
set -euo pipefail
cd "$(dirname "$0")/.."
source ../../quality/images.env
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
here=generated/try-vault; failed=0
export COMPOSE_PROJECT_NAME=healthpack-try-vault VAULT_SETTINGS=$here/settings VAULT_FILES=./$here/vault
[[ ! -e "$here" ]] || rm -r "$here"
mkdir -p generated; chmod 700 generated
../../scripts/production.sh settings-to "$here" healthpack.test nobody@healthpack.test
cat >> "$here/settings" <<'END_OF_SETTINGS'
S3_ENDPOINT=http://storage:9000
S3_ACCESS_KEY=try-storage-key
S3_SECRET_KEY='odd $characters "and" #more'
MAIL_HOST=mail
MAIL_PASSWORD='try mail password'
END_OF_SETTINGS

compose() { docker compose -f compose.yaml -f vault.compose.yaml --env-file "$here/settings" "$@"; }
remove() { compose down -v -t 5 > /dev/null 2>&1 || true; rm -rf "$here"; }
trap remove EXIT
check() { local what="$1"; shift; if "$@" > "$here/last.log" 2>&1; then echo "  ok    $what"; else echo "  FAIL  $what"; tail -4 "$here/last.log"; failed=1; fi; }
refused() { ! "$@"; }
is() { [[ "$2" == "$1" ]] || { echo "expected $1, got $2"; false; }; }
setting() { sed -n "s/^$1=//p" "$here/settings" | tail -1; }

# A container beside Vault that has the file of one service, and asks for the path of another or its own
ask() { # whose file, whose path, name of the secret: prints its value, or the status of a refusal
  [[ -f "$here/vault/$1/secret-id" ]] || { echo "no file"; return; }   # Docker would make a folder in its place
  docker run --rm -i --network "${COMPOSE_PROJECT_NAME}_inside" -v "$PWD/$here/vault/$1/secret-id:/run/secrets/vault-secret-id:ro,z" \
    --entrypoint sh "$CURL_IMAGE" -s -- "$1" "$2" <<'END_OF_QUESTIONS' | jq -r --arg name "$3" '.data.data[$name] // .status'
answer() { curl -s -m 5 -w '{"status": %{http_code}}' "$@"; }
login=$(printf '{"role_id": "%s", "secret_id": "%s"}' "$1" "$(cat /run/secrets/vault-secret-id)" | answer --json @- http://vault:8200/v1/auth/approle/login)
token=$(echo "$login" | sed -n 's/.*"client_token":"\([^"]*\)".*/\1/p')
[ -n "$token" ] || { echo "$login" | tail -n 1 | grep -o '{"status.*'; exit; }
body=$(answer -H "X-Vault-Token: $token" "http://vault:8200/v1/healthpack/data/$2")
case "$body" in *'"status": 200}') echo "${body%\{\"status*}" ;; *) echo "$body" | grep -o '{"status.*' ;; esac
END_OF_QUESTIONS
}

check "the first start" ./vault/setup.sh
cp "$here/last.log" "$here/setup.log"
check "shows no secret" refused grep -qE '[0-9a-f]{48}|hvs\.|try mail|odd ' "$here/setup.log"
check "the owner's file has the key and a login, and no root token" is "unseal_key operator_secret_id" \
  "$(cut -d= -f1 "$here/vault/owner-key" | xargs)"

password=$(setting DB_PASSWORD_PATIENT)
check "a service reads its own password" is "$password" "$(ask patient-service patient-service DB_PASSWORD)"
check "every character of a secret arrives" is 'odd $characters "and" #more' "$(ask document-service document-service S3_SECRET_KEY)"
check "another service's path is refused" is 403 "$(ask patient-service audit-service AUDIT_KEY)"

# What Docker would give the containers: no service may still get a value that is in Vault
compose --profile '*' config --format json > "$here/config.json"
check "no service has a secret in its environment" jq -en --rawfile settings "$here/settings" '
  [$settings | split("\n")[] | capture("^[A-Z0-9_]*(PASSWORD|SECRET|KEY|TOKEN)[A-Z0-9_]*=(?<value>.+)$").value] as $secrets
  | input.services | [to_entries[] | select(.value.environment.KEYCLOAK_JWKS_URI)] as $ours
  | ($ours | length) == 15 and ([$ours[].value.environment[] | select(IN($secrets[]))] - ['"$(setting VAPID_PUBLIC_KEY | jq -R .)"'] == [])' "$here/config.json"

docker compose -f compose.yaml -f vault.compose.yaml --env-file "$here/settings" restart -t 5 vault > /dev/null 2>&1
sleep 1
check "after a restart Vault is sealed" is 503 "$(ask patient-service patient-service DB_PASSWORD)"
mv "$here/vault/owner-key" "$here/key-of-the-owner"
check "without the owner's key it stays so" refused ./vault/setup.sh unseal
check "the owner opens it from another computer" env VAULT_KEY=/dev/stdin ./vault/setup.sh unseal < "$here/key-of-the-owner"
check "and the service reads its password again" is "$password" "$(ask patient-service patient-service DB_PASSWORD)"

export VAULT_KEY=$here/key-of-the-owner
check "a changed secret" ./vault/setup.sh change RABBITMQ_PASSWORD <<< changed-by-hand
check "reaches every service that uses it" is "changed-by-hand changed-by-hand" \
  "$(ask lab-service lab-service RABBITMQ_PASSWORD) $(ask chat-service chat-service RABBITMQ_PASSWORD)"
check "the audit key can't be changed" refused ./vault/setup.sh change AUDIT_KEY <<< another
check "what only services need leaves the settings" ./vault/setup.sh clean-settings <<< COPIED
check "and only that" is "in-vault in-vault 'try mail password' $password" \
  "$(setting AUDIT_KEY) $(setting S3_SECRET_KEY) $(setting MAIL_PASSWORD) $(setting DB_PASSWORD_PATIENT)"

mv "$here/vault/lab-service/secret-id" "$here/stolen"
before=$(< "$here/vault/patient-service/secret-id")
check "the setup can run again" ./vault/setup.sh
check "it keeps what works" is "$before" "$(< "$here/vault/patient-service/secret-id")"
check "it keeps a secret that was changed by hand, and gives a lost secret ID again" is changed-by-hand \
  "$(ask lab-service lab-service RABBITMQ_PASSWORD)"
cp "$here/stolen" "$here/vault/lab-service/secret-id"
check "the lost one is worthless" is 400 "$(ask lab-service lab-service RABBITMQ_PASSWORD)"
exit $failed
