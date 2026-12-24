#!/usr/bin/env bash
# The first administrator, made inside the Keycloak container: its administration isn't public, and a new server has no
# user yet. Called by scripts/production.sh, which sets COMPOSE_ARGUMENTS.
#
#   admin.sh <login> <email> <first name> <last name>      prints a password that works for one login
set -euo pipefail
read -ra COMPOSE <<< "${COMPOSE_ARGUMENTS:-}"
login="${1:?which login?}"; email="${2:?which email?}"; first="${3:?which first name?}"; last="${4:?which last name?}"
password=$(openssl rand -base64 18)

# Everything goes in through stdin: every user of the server can read the arguments of a command
{
  printf 'login=%q email=%q first=%q last=%q password=%q\n' "$login" "$email" "$first" "$last" "$password"
  cat <<'END'
set -euo pipefail
kcadm() { /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/first-admin 2>&1 | grep -vE '^(Logging into|Created new)' || [[ "${PIPESTATUS[0]}" == 0 ]]; }
trap 'rm -f /tmp/first-admin' EXIT
log_in() { kcadm config credentials --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD"; }
log_in || { echo "first-admin can't log in anymore. Add people on Keycloak's pages instead"; exit 1; }
# The administration logs in at the realm master, whose public address Caddy refuses. So it gets the one of the tunnel
kcadm update realms/master -s "attributes.frontendUrl=$KC_HOSTNAME_ADMIN"
log_in   # a login is only good for the address it was made at
for realm in master healthpack; do
  role=ADMIN; [[ $realm == healthpack ]] || role=admin
  kcadm create users -r $realm -s username="$login" -s email="$email" -s firstName="$first" -s lastName="$last" -s emailVerified=true -s enabled=true
  kcadm set-password -r $realm --username "$login" --new-password "$password" --temporary
  kcadm add-roles -r $realm --uusername "$login" --rolename $role
done
END
} | docker compose "${COMPOSE[@]}" exec -T keycloak bash -s >&2   # only the password goes to stdout
echo "$password"
