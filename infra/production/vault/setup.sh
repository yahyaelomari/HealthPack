#!/usr/bin/env bash
# HashiCorp Vault on the server. docs/vault.md explains each step.
#
#   setup.sh                          first start, and again whenever vault.compose.yaml or the settings have something new
#   setup.sh unseal                   opens Vault after a restart
#   setup.sh change <NAME> [service]  a new value for a secret. Asks for it, or reads it from a pipe
#   setup.sh clean-settings           takes what is in Vault now out of the settings file
#
# All but the last need the owner's key: generated/vault/owner-key, or the file that VAULT_KEY names (/dev/stdin works).
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
export VAULT_FILES="${VAULT_FILES:-./generated/vault}"
settings="${VAULT_SETTINGS:-generated/settings}"
key_file="${VAULT_KEY:-$VAULT_FILES/owner-key}"
key=""; [[ ! -r "$key_file" ]] || key=$(< "$key_file")   # first of all, because it may come through a pipe
unset VAULT_TOKEN

fail() { echo "vault: $1" >&2; exit 1; }
[[ -e "$settings" ]] || fail "$settings doesn't exist. scripts/production.sh settings writes it"
without_vault() { docker compose -f compose.yaml --env-file "$settings" "$@"; }
compose() { docker compose -f compose.yaml -f vault.compose.yaml --env-file "$settings" "$@"; }
# A secret goes in through a pipe, never as an argument: every user of a server can read the arguments of a command
vault() { docker exec -i -e VAULT_TOKEN "$container" vault "$@"; }

# Which service needs what stands in vault.compose.yaml and nowhere else: {"patient-service": ["DB_PASSWORD", ...], ...}
needs=$(compose config --format json |
  jq -c '.services | map_values(.environment.HEALTHPACK_VAULT_SECRETS // empty | split(","))')
services=$(jq -r 'keys[]' <<< "$needs")

status() { vault status -format=json 2> /dev/null | jq -r "$1" || true; }   # it calls being sealed a failure
wait_until() { # what, command...
  local what="$1"; shift
  for _ in $(seq 60); do if "$@" > /dev/null 2>&1; then return; fi; sleep 0.5; done
  fail "$what. Its log says why: docker logs $container"
}
answers() { [[ -n "$(status .version)" ]]; }
ready() { docker exec "$container" wget -q -O /dev/null http://127.0.0.1:8200/v1/sys/health; }

start() {
  compose --progress quiet up -d --no-build vault
  container=$(compose ps -q vault)
  wait_until "Vault doesn't answer" answers
}

in_key() { sed -n "s/^$1=//p" <<< "$key"; }
unseal() {
  [[ -n "$key" ]] || fail "the owner's key isn't in $key_file. Bring it back, or name its file in VAULT_KEY"
  [[ "$(status .sealed)" == false ]] || in_key unseal_key | vault write sys/unseal key=- > /dev/null || fail "this key doesn't open Vault"
  wait_until "Vault is open but doesn't work" ready
}

login() { vault write -field=token auth/approle/login role_id="$1" secret_id=-; }   # reads the secret ID from its input

# One key opens Vault, because one person runs this server. Several keys for several people is what Vault is made for
first_start() {
  local made secret_id
  [[ -z "$key" ]] || fail "$key_file belongs to an older Vault. Move it away first"
  mkdir -p "$(dirname "$key_file")"
  made=$(vault operator init -key-shares=1 -key-threshold=1 -format=json)
  key="unseal_key=$(jq -r '.unseal_keys_b64[0]' <<< "$made")"
  echo "$key" > "$key_file"
  unseal
  VAULT_TOKEN=$(jq -r .root_token <<< "$made"); export VAULT_TOKEN
  vault secrets enable -path=healthpack -version=2 kv
  vault auth enable approle
  vault policy write healthpack-operator - < vault/operator.hcl
  vault write auth/approle/role/operator role_id=operator token_policies=healthpack-operator \
    token_no_default_policy=true token_ttl=10m token_max_ttl=10m
  secret_id=$(vault write -f -field=secret_id auth/approle/role/operator/secret-id)
  key+=$'\n'"operator_secret_id=$secret_id"
  echo "$key" > "$key_file"
  vault token revoke -self   # the root token. From here on there is none
  unset VAULT_TOKEN
}

open_as_owner() {
  start
  if [[ "$(status .initialized)" != true ]]; then first_start > /dev/null; fi
  unseal
  [[ -n "$(in_key operator_secret_id)" ]] ||
    fail "the first start was interrupted, so Vault is still empty. Remove its container, its volume and $key_file, and run this again"
  VAULT_TOKEN=$(in_key operator_secret_id | login operator); export VAULT_TOKEN
}

# What each service would get without Vault: {"patient-service": {"DB_PASSWORD": "...", ...}, ...}. Compose writes $ as $$
from_settings() {
  without_vault config --format json | jq -c --argjson needs "$needs" '.services as $services
    | $needs | with_entries(.key as $service | .value |= (map(. as $name | $services[$service].environment
        | if has($name) then {($name): (.[$name] // "" | gsub("\\$\\$"; "$"))} else error("compose.yaml gives \($service) no \($name)") end) | add))'
}

# What Vault doesn't have yet comes from the settings. What it has stays: the settings may be older
fill() { # service, {"NAME": "value from the settings", ...}
  local there wanted
  there=$(vault kv get -mount=healthpack -format=json "$1" 2> /dev/null | jq -c .data) || there='{}'
  wanted=$(jq -nc 'input as $settings | (input.data // {}) as $there
    | $settings | with_entries(if ($there[.key] // "") != "" then .value = $there[.key] else . end)' <(echo "$2") <(echo "$there"))
  if jq -e 'any(.[]; . == "in-vault")' <<< "$wanted" > /dev/null; then
    fail "$settings doesn't hold a secret of $1 anymore, and Vault doesn't have it either. Put it back from your copy"
  fi
  jq -ne 'input as $wanted | $wanted == (input.data // {})' <(echo "$wanted") <(echo "$there") > /dev/null ||
    # Only if nobody wrote in between
    vault kv put -mount=healthpack -cas="$(jq '.metadata.version // 0' <<< "$there")" "$1" - <<< "$wanted" > /dev/null
}

can_read() { # service: logs in like it, and reads its path
  local token
  [[ -s "$VAULT_FILES/$1/secret-id" ]] && token=$(login "$1" < "$VAULT_FILES/$1/secret-id") &&
    VAULT_TOKEN="$token" vault kv get -mount=healthpack "$1"
}

# The right to read its own path and nothing else, and a new secret ID. Everything in one go, because each docker exec
# takes a while. The login of a service lasts a minute: it needs it once, when it starts
let_in() { # service...
  local service secret_id
  # shellcheck disable=SC2016   # these are variables of the shell in the container
  docker exec -e VAULT_TOKEN "$container" sh -ec '
    for service; do
      {
        # With the role goes every secret ID that it ever had
        vault delete "auth/approle/role/$service"
        echo "path \"healthpack/data/$service\" { capabilities = [\"read\"] }" | vault policy write "healthpack-$service" -
        vault write "auth/approle/role/$service" role_id="$service" token_policies="healthpack-$service" \
          token_no_default_policy=true token_ttl=1m token_max_ttl=1m
      } > /dev/null
      secret_id=$(vault write -f -field=secret_id "auth/approle/role/$service/secret-id")
      echo "$service $secret_id"
    done' sh "$@" |
    while read -r service secret_id; do
      mkdir -p "$VAULT_FILES/$service"
      echo "$secret_id" > "$VAULT_FILES/$service/secret-id"
      # For the user of the container. Nobody else on this server gets through generated/
      chmod 644 "$VAULT_FILES/$service/secret-id"
    done
}

setup() {
  local values service new=()
  values=$(from_settings)
  for service in $services; do
    fill "$service" "$(jq -c --arg service "$service" '.[$service]' <<< "$values")"
    can_read "$service" > /dev/null 2>&1 || new+=("$service")
  done
  [[ ${#new[@]} == 0 ]] || let_in "${new[@]}"
  echo "Vault holds the secrets of $(wc -w <<< "$services") services, and each can read its own."
}

change() { # NAME, service
  local name="$1" users value service
  users=$(jq -r --arg name "$name" --arg only "$2" \
    'to_entries[] | select((.value | index($name)) and ($only == "" or .key == $only)) | .key' <<< "$needs")
  [[ -n "$users" ]] || fail "no service gets $name from Vault"
  [[ "$name" != AUDIT_KEY ]] || fail "with another AUDIT_KEY the whole audit log looks forged. Nothing was changed"
  [[ "$name" != DB_PASSWORD || -n "$2" ]] || fail "every service has a database password of its own. Say which: change DB_PASSWORD patient-service"
  if [[ -t 0 ]]; then read -rsp "New value of $name: " value; echo; else IFS= read -r value || true; fi
  [[ -n "$value" ]] || fail "the new value is empty. Nothing was changed"
  open_as_owner
  for service in $users; do
    printf '%s' "$value" | vault kv patch -mount=healthpack "$service" "$name=-" > /dev/null
  done
  echo "Changed. Do the same in your own copy of the settings. A service reads its secrets when it starts, so:"
  echo "scripts/production.sh compose restart ${users//$'\n'/ }"
}

# Only what Vault has, and what no other container gets: PostgreSQL, RabbitMQ and the alerts need some of them too
clean_settings() {
  local service token held='{}' answer names name
  echo "This removes secrets from $settings that only the services need. Your own copy is then the only one outside Vault."
  read -rp "Type COPIED if $settings is in your password manager: " answer
  [[ "$answer" == COPIED ]] || fail "nothing was changed"
  start
  for service in $services; do   # each with its own login, which proves that it works
    token=$(login "$service" < "$VAULT_FILES/$service/secret-id") || fail "$service can't log in. Run setup.sh first"
    held=$(jq -c --arg service "$service" '. + {($service): input.data.data}' \
      <(echo "$held") <(VAULT_TOKEN="$token" vault kv get -mount=healthpack -format=json "$service"))
  done
  names=$(jq -nr 'input as $settings | input as $held
    | [input.services[].environment // {} | .[] | strings | gsub("\\$\\$"; "$")] as $elsewhere
    | [$settings | to_entries[] | .key as $service | .value | to_entries[] | . + {held: $held[$service][.key]}]
    | group_by(.key)[]
    | select(all(.[]; .value as $value | $value != "" and $value != "in-vault" and (.held // "") != ""
        and all($elsewhere[]; contains($value) | not)))
    | .[0].key' <(from_settings) <(echo "$held") <(compose --profile '*' config --format json))
  for name in $names; do sed -i "s/^$name=.*/$name=in-vault/" "$settings"; done
  echo "Only in Vault now:" ${names:-nothing new}
}

remind() { [[ ! -f "$VAULT_FILES/owner-key" ]] || echo "Take infra/production/$(realpath --relative-to=. "$VAULT_FILES/owner-key") away from this server: it opens Vault and changes everything in it."; }

case "${1:-}" in
  "") open_as_owner; setup; remind ;;
  unseal)
    start; unseal
    echo "Vault is open. Services that couldn't start try again by themselves, at least once a minute."; remind ;;
  change) change "${2:?usage: setup.sh change <NAME> [service]}" "${3:-}"; remind ;;
  clean-settings) clean_settings ;;
  *) sed -n 2,9p vault/setup.sh; exit 2 ;;
esac
