#!/usr/bin/env bash
# Makes a server a demo that strangers may try, or puts a demo back to its beginning. Called by scripts/production.sh
# demo, which sets COMPOSE_ARGUMENTS.
#
# The first time, it makes three logins with a password that everybody may know, and loads the invented people of
# infra/demo. Every other time, it throws away all that visitors wrote and loads those people again. Their appointments
# count from today, so a demo needs this every night anyway.
set -euo pipefail
cd "$(dirname "$0")"
read -ra COMPOSE <<< "${COMPOSE_ARGUMENTS:-}"
compose() { docker compose "${COMPOSE[@]}" "$@"; }
sql() { compose exec -T postgres psql -v ON_ERROR_STOP=1 -q -At -U postgres -d "$@"; }
fail() { echo "demo: $1" >&2; exit 1; }
# Everything that people can write to. The codes in terminology belong to nobody, and the logins stay as they are
DATABASES=(identity patient scheduling clinical lab pharmacy billing document notification audit chat ai)
MARK="HealthPack demo"

exec 9< demo.sh; flock -n 9 || fail "it is running already"

is_demo() { [[ "$(sql postgres <<< "select shobj_description(oid, 'pg_database') from pg_database where datname = 'postgres'")" == "$MARK" ]]; }

logins() { # with the IDs that infra/demo/identity.sql links to a patient and a practitioner
  compose exec -T keycloak bash -s <<'END'
set -euo pipefail
kcadm() { /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/demo; }
trap 'rm -f /tmp/demo /tmp/people.json' EXIT
kcadm config credentials --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME" \
  --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" 2> /dev/null || { echo "demo: first-admin can't log in anymore, and only that login can make the others" >&2; exit 1; }

# Everybody who is logged in may change their own password, with a link that anybody can type. Here that would lock out
# all others, so nobody can. One after the other: each command is a Java program, and this container has 1 GB
for action in $(kcadm get authentication/required-actions -r healthpack --fields alias,enabled --format csv --noquotes | sed -n 's/,true$//p'); do
  kcadm update "authentication/required-actions/$action" -r healthpack -s enabled=false
done
for client in $(kcadm get clients -r healthpack --fields id,clientId --format csv --noquotes | sed -nE 's/,account(-console)?$//p'); do
  kcadm update "clients/$client" -r healthpack -s enabled=false
done

# Five wrong passwords block a login for a while, and two visitors at the same moment look like an attack too. That
# protects a secret password, and these are public: here it would only let one visitor lock out the others
kcadm update realms/healthpack -s bruteForceProtected=false

person() { # last part of the ID, login, first name, last name, role
  printf '{"id": "aaaaaaaa-0000-4000-8000-00000000000%s", "username": "%s", "email": "%s@example.com", "emailVerified": true,
    "enabled": true, "firstName": "%s", "lastName": "%s", "realmRoles": ["%s"],
    "credentials": [{"type": "password", "value": "healthpack-demo"}]}' "$1" "$2" "$2" "$3" "$4" "$5"
}
echo "{\"ifResourceExists\": \"OVERWRITE\", \"users\": [$(person 1 pat.jones Pat Jones PATIENT),
  $(person 2 dr.doe Jamie Doe PRACTITIONER), $(person 5 sam.lee Sam Lee PHARMACIST)]}" > /tmp/people.json
kcadm create partialImport -r healthpack -f /tmp/people.json > /dev/null
END
}

login_page() { # A realm that exists already doesn't learn from its file anymore, so this says it again every time
  compose exec -T keycloak bash -s <<'END'
set -euo pipefail
kcadm() { /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/page; }
trap 'rm -f /tmp/page' EXIT
kcadm config credentials --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME" \
  --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" 2> /dev/null
kcadm update realms/healthpack -s loginTheme=healthpack -s internationalizationEnabled=true \
  -s 'supportedLocales=["ar","fr","en"]' -s defaultLocale=ar
IFS=, read -r client callback _ < <(kcadm get clients -r healthpack -q clientId=healthpack-web --fields id,redirectUris --format csv --noquotes)
kcadm update "clients/$client" -r healthpack -s "baseUrl=${callback%login/callback}"
# The login page shows the password that everybody may know
for language in ar fr en; do
  echo '{"demoPassword": "healthpack-demo"}' | kcadm create "realms/healthpack/localization/$language" -f - > /dev/null
done
END
}

start_over() { # empty databases, which the services fill with their tables when they start
  local services=("${DATABASES[@]/%/-service}") name
  compose stop "${services[@]}"
  for name in "${DATABASES[@]}"; do
    echo "drop database if exists $name with (force);"
    echo "create database $name owner $name;"
    echo "revoke all on database $name from public;"
  done | sql postgres
  sql ai <<< 'create extension vector'   # as databases.sh does it: only a superuser may
  compose exec -T redis redis-cli flushall > /dev/null   # names and times of people who are gone
  compose up -d --wait --wait-timeout 600 "${services[@]}"
}

if is_demo; then
  start_over
else
  patients=$(sql patient <<< 'select count(*) from patient')
  [[ "$patients" == 0 ]] || fail "there are $patients patients on this server, and a demo throws everything away. Nothing was changed"
  logins
  sql postgres <<< "comment on database postgres is '$MARK'"
fi
login_page
for file in ../demo/*.sql; do sql "$(basename "$file" .sql)" -1 < "$file"; done
