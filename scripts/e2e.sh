#!/usr/bin/env bash
# The flows of HealthPack in a real browser, against the whole production setup on this computer.
# docs/end-to-end-tests.md explains it.
#
#   scripts/e2e.sh                    starts the setup as a demo, runs every flow, puts the demo back to its beginning,
#                                     tries it like a visitor, and removes the setup again
#   scripts/e2e.sh --running [flow]   uses a setup that is up already (scripts/production.sh try keep demo), for writing
#                                     tests. With a flow, such as "booking", only that one
#
# Needs the images of scripts/images.sh and 10 GB of free memory. What failed is in .factory/e2e/failed/
set -euo pipefail
cd "$(dirname "$0")/.."
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
project=healthpack-try; here=infra/production/generated/try; out=.factory/e2e
running=""; [[ "${1:-}" != --running ]] || { running=1; shift; }
[[ -n "$running" || $# -eq 0 ]] || { sed -n 2,12p "$0"; exit 2; }
# The version of Playwright decides which browsers it needs, so the image follows it
image="mcr.microsoft.com/playwright:v$(jq -r '.devDependencies["@playwright/test"]' e2e/package.json)-noble"

containers() { docker ps -aq --filter "label=com.docker.compose.project=$project"; }
remove() { docker compose -p "$project" down -v --remove-orphans -t 5 > /dev/null 2>&1 || true; rm -rf "$here"; }
if [[ -z "$running" ]]; then
  [[ -z "$(containers)" ]] || { echo "e2e: the setup is up already. Use --running, or remove it" >&2; exit 2; }
  free=$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)
  (( free >= 10 )) || { echo "e2e: this needs 10 GB of free memory, and there are $free" >&2; exit 2; }
  trap remove EXIT
  scripts/production.sh try keep demo
fi
[[ -n "$(containers)" ]] || { echo "e2e: no setup is up. scripts/production.sh try keep demo starts it" >&2; exit 2; }

# The people of this run. Keycloak has the logins, so its own command line makes them. The services know nobody yet:
# registering them is part of the flows
rm -rf "$out"; mkdir -p "$out/people"
run=$(openssl rand -hex 3); password=$(openssl rand -hex 12)
kcadm() { # what to do; it reads from stdin
  docker exec -i "$project-keycloak-1" sh -c '
    cd /opt/keycloak/bin
    ./kcadm.sh config credentials --config /tmp/kcadm --server http://localhost:8080 --realm master \
      --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" 2> /dev/null
    ./kcadm.sh "$@" --config /tmp/kcadm -r healthpack' sh "$@"
}
PASSWORD="$password" jq -n --arg run "$run" '
  def user($name; $role): {username: "\($name).\($run)", email: "\($name).\($run)@logins.example", emailVerified: true,
    enabled: true, firstName: "Test", lastName: $name, realmRoles: [$role],
    credentials: [{type: "password", value: env.PASSWORD}]};
  {ifResourceExists: "FAIL", users: [user("pharmacist"; "PHARMACIST"), (range(1; 4) | user("admin\(.)"; "ADMIN")),
    (range(1; 13) | user("patient\(.)"; "PATIENT")), (range(1; 11) | user("practitioner\(.)"; "PRACTITIONER"))]}' |
  kcadm create partialImport -f - > "$out/people/import.log" 2>&1 || { cat "$out/people/import.log" >&2; exit 1; }
kcadm get users -q "search=*.$run" -q max=100 --fields id,username < /dev/null |
  PASSWORD="$password" jq '
    def named($name): map(select(.username | startswith($name)));
    {password: env.PASSWORD, admins: named("admin"), pharmacist: named("pharmacist")[0],
     patients: named("patient"), practitioners: named("practitioner")}' > "$out/people/logins.json"

# As the user who started this, or what it writes would belong to root
browser=(docker run --rm --init --user "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD/e2e:/e2e:z" -w /e2e)
if [[ e2e/package-lock.json -nt e2e/node_modules/.package-lock.json ]]; then
  "${browser[@]}" "$image" npm ci --no-audit --no-fund --loglevel=error
fi

# On two networks: on "edge" the public names lead to Caddy, and the mailbox and the storage, which a real server has
# elsewhere, are on "inside". The browser itself only finds the public names and the storage
certificate=$(openssl x509 -in "$here/certificate/certificate.pem" -pubkey -noout | openssl pkey -pubin -outform der |
  openssl dgst -sha256 -binary | base64)
LABORATORY_SECRET=$(sed -n 's/^LABORATORY_CLIENT_SECRET=//p' "$here/settings"); export LABORATORY_SECRET
flows() { # folder in e2e/, what to give to Playwright...
  "${browser[@]}" --network "${project}_edge" --network "${project}_inside" --shm-size 1g \
    -v "$PWD/$out:/results:z" -v "$PWD/$here/certificate/certificate.pem:/ca.pem:ro,z" \
    -e NODE_EXTRA_CA_CERTS=/ca.pem -e CERTIFICATE="$certificate" -e LABORATORY_SECRET \
    -e PEOPLE=/results/people -e RESULTS=/results/failed -e FLOWS="$1" "$image" node_modules/.bin/playwright test "${@:2}"
}
demo() {
  COMPOSE_ARGUMENTS="-p $project -f compose.yaml -f demo.compose.yaml -f try.compose.yaml --env-file generated/try/settings" \
    infra/production/demo.sh > "$here/demo.log" 2>&1 || { tail -20 "$here/demo.log"; echo "  FAIL  the demo"; exit 1; }
}
patients() { docker exec "$project-postgres-1" psql -U postgres -d patient -Atc 'select count(*) from patient'; }

[[ -z "$running" ]] || { flows flows "$@"; exit; }
demo; invented=$(patients)
flows flows
demo; left=$(patients)
[[ "$left" == "$invented" ]] || { echo "  FAIL  the demo starts over with $left patients, and began with $invented"; exit 1; }
flows demo
