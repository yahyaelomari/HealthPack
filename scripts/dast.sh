#!/usr/bin/env bash
# DAST: OWASP ZAP attacks one service through its OpenAPI spec or its GraphQL schema, logged in with a Keycloak token.
# Everything it attacks is a throwaway copy on a private Docker network (Postgres, Keycloak, the
# service), removed at the end. No host port is opened and the development databases are not touched.
#
#   scripts/dast.sh clinical-service [user]     user: dr.doe (default), pat.jones or admin.user, or a client
#                                               with a login of its own, such as healthpack-laboratory
#
# Works for REST services that need only Postgres and Keycloak to start. A service that calls others over gRPC gets real
# ones beside it (see the list below), and billing-service a stand-in for Stripe, so its
# calls answer instead of 503. pat.jones and dr.doe are linked to the patient and the practitioner in quality/dast/.
# Exit: 0 clean, 1 findings, 2 the scan did not run properly. Reports: .factory/dast/<service>/
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib.sh; source quality/images.env
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
[[ -n "${1:-}" ]] || { sed -n 2,12p "$0"; exit 2; }
mod="$(resolve_module "$1")"; svc="$(basename "$mod")"; user="${2:-dr.doe}"
port=$(sed -nE 's/^server\.port=\$\{SERVER_PORT:([0-9]+)\}.*/\1/p' "$mod/src/main/resources/application.properties")
[[ -n "$port" ]] || { echo "dast: no server.port in $mod" >&2; exit 2; }
db="${svc%-service}"; net="hp-dast-$$"; out="$PWD/.factory/dast/$svc"
props="$mod/src/main/resources/application.properties"
beside=(); projects="$mod"   # the services it calls
for name in identity patient terminology clinical scheduling lab pharmacy; do
  if [[ $svc != "$name-service" ]] && grep -q "${name^^}_GRPC_TARGET" "$props"; then beside+=("$name"); projects+=",services/$name-service"; fi
done
schema=$(find "$mod/src/main/resources/graphql" -name '*.graphqls' 2>/dev/null | head -1 || true)   # empty for a REST service
rm -rf "$out"; mkdir -p "$out"; chmod 777 "$out"   # ZAP writes as its own user

use_jdk25
# shellcheck disable=SC2086   # several folders
( maven_lock; forget_jars ${projects//,/ }; ./mvnw -B -ntp -q -pl "$projects" -am package -DskipTests )
jar_of() { ls "$1"/target/*.jar | grep -v original | head -1; }
cp "$(jar_of "$mod")" "$out/app.jar"
for name in "${beside[@]}"; do cp "$(jar_of "services/$name-service")" "$out/$name.jar"; done

cleanup() {
  docker logs "$net-app" > "$out/service.log" 2>&1 || true
  docker rm -fv "$net-app" "${beside[@]/#/$net-}" "$net-redis" "$net-stripe" "$net-kc" "$net-db" >/dev/null 2>&1 || true
  docker network rm "$net" >/dev/null 2>&1 || true
  rm -f "$out"/*.jar
}
trap cleanup EXIT
docker network create "$net" >/dev/null
docker run -d --name "$net-db" --network "$net" --network-alias db -e POSTGRES_USER=healthpack -e POSTGRES_PASSWORD=healthpack -e POSTGRES_DB="$db" pgvector/pgvector:pg17-bookworm >/dev/null
docker run -d --name "$net-kc" --network "$net" --network-alias keycloak -v "$PWD/infra/keycloak:/opt/keycloak/data/import:ro,z" quay.io/keycloak/keycloak:26.4 start-dev --import-realm >/dev/null

web() { docker run --rm -i --network "$net" "$CURL_IMAGE" -s "$@"; }
wait_for() {   # url, container; gives up at once if the container has exited
  for _ in $(seq 45); do
    web -m 5 -f -o /dev/null "$1" && return
    [[ "$(docker inspect -f '{{.State.Running}}' "$2")" == true ]] || break
    sleep 2
  done
  echo "dast: $1 never came up. Last errors:" >&2; docker logs "$2" 2>&1 | grep -E 'ERROR|Caused by' | tail -5 | cut -c1-300 >&2; exit 2
}
redis_env=()
if grep -q REDIS_HOST "$props"; then   # without it, some requests would only ever see 503
  docker run -d --name "$net-redis" --network "$net" --network-alias redis redis:8-alpine >/dev/null
  redis_env=(-e REDIS_HOST=redis)
fi
stripe_env=()
if grep -q STRIPE_API_BASE "$props"; then   # never the real one. The ZAP image has Python, so this needs no other image
  docker run -d --name "$net-stripe" --network "$net" --network-alias stripe -v "$PWD/quality/dast/stripe.py:/stripe.py:ro,z" \
    --entrypoint python3 "$ZAP_IMAGE" /stripe.py >/dev/null
  stripe_env=(-e STRIPE_API_BASE=http://stripe:8000 -e STRIPE_API_KEY=invented -e STRIPE_WEBHOOK_SECRET=invented)
fi
issuer=http://keycloak:8080/realms/healthpack
wait_for "$issuer" "$net-kc"
kc_env=(-e KEYCLOAK_ISSUER_URI="$issuer" -e KEYCLOAK_JWKS_URI="$issuer/protocol/openid-connect/certs" -e KEYCLOAK_TOKEN_URI="$issuer/protocol/openid-connect/token")
grpc_env=()
until docker exec "$net-db" pg_isready -q -U healthpack -d "$db"; do sleep 1; done
for name in "${beside[@]}"; do
  props="services/$name-service/src/main/resources/application.properties"
  docker exec "$net-db" createdb -U healthpack "$name"
  docker run -d --name "$net-$name" --network "$net" --network-alias "$name" -v "$out/$name.jar:/app.jar:ro,z" \
    -e DB_URL="jdbc:postgresql://db:5432/$name" "${kc_env[@]}" "$JRE_IMAGE" java -jar /app.jar >/dev/null
  grpc_env+=(-e "${name^^}_GRPC_TARGET=static://$name:$(sed -nE 's/^spring\.grpc\.server\.port=\$\{GRPC_PORT:([0-9]+)\}.*/\1/p' "$props")")
done
for name in "${beside[@]}"; do
  props="services/$name-service/src/main/resources/application.properties"
  # Up and serving. Their readiness would also ask for Redis, which isn't here and which they can do without
  wait_for "http://$name:$(sed -nE 's/^server\.port=\$\{SERVER_PORT:([0-9]+)\}.*/\1/p' "$props")/actuator/health/liveness" "$net-$name"
  if [[ -f "quality/dast/$name-service.sql" ]]; then docker exec -i "$net-db" psql -q -v ON_ERROR_STOP=1 -U healthpack -d "$name" < "quality/dast/$name-service.sql"; fi
done
docker run -d --name "$net-app" --network "$net" --network-alias app -v "$out/app.jar:/app.jar:ro,z" \
  -e DB_URL="jdbc:postgresql://db:5432/$db" "${kc_env[@]}" "${grpc_env[@]}" "${redis_env[@]}" "${stripe_env[@]}" \
  "$JRE_IMAGE" java -jar /app.jar >/dev/null
wait_for "http://app:$port$([[ -n "$schema" ]] && echo /actuator/health/liveness || echo /v3/api-docs)" "$net-app"

# The realm file holds invented demo users for local use
pass=$(jq -r --arg u "$user" '.users[]|select(.username==$u)|.credentials[0].value' infra/keycloak/healthpack-realm.json)
secret=$(jq -r --arg u "$user" '.clients[]|select(.clientId==$u)|.secret // empty' infra/keycloak/healthpack-realm.json)
if [[ -n "$secret" ]]; then login=(-d grant_type=client_credentials -d "client_id=$user" --data-urlencode "client_secret=$secret")
else login=(-d grant_type=password -d client_id=healthpack-web -d "username=$user" --data-urlencode "password=$pass"); fi
token=$(web "$issuer/protocol/openid-connect/token" "${login[@]}" | jq -r '.access_token // empty')
[[ -n "$token" ]] || { echo "dast: no token for $user" >&2; exit 2; }
# A scan whose token is refused only ever sees 401s and looks clean, so prove the token works first.
code=$(web -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $token" "http://app:$port/dast-token-check")
[[ "$code" != 401 && "$code" != 000 ]] || { echo "dast: the service refused the token ($code)" >&2; exit 2; }

# ZAP fills a UUID parameter with its name ("id"), which the service rejects before any real code runs.
# Give it valid values, and rows to go with them if quality/dast/<service>.sql exists.
uuid=11111111-1111-4111-8111-111111111111
if [[ -n "$schema" ]]; then   # for GraphQL, the hook sends queries with these values. ZAP makes the others from the schema
  cp "$schema" "$out/schema.graphqls"; cp quality/dast/graphql.py "$out/"
  what=(-t "http://app:$port/graphql" -f graphql --schema schema.graphqls --hook /zap/wrk/graphql.py)
else
  what=(-t openapi.json -f openapi)
  web "http://app:$port/v3/api-docs" | jq --arg id "$uuid" --arg url "http://app:$port" '
  walk(if type=="object" and .format=="uuid" then .example=$id
       elif type=="object" and .format=="date-time" then .example="2026-01-05T10:00:00Z"
       elif type=="object" and has("in") and (.schema.example?!=null) then .example=.schema.example else . end) | .servers=[{url:$url}]' > "$out/openapi.json"
fi
seed="quality/dast/$svc.sql"
if [[ -f "$seed" ]]; then docker exec -i "$net-db" psql -q -v ON_ERROR_STOP=1 -U healthpack -d "$db" < "$seed"
elif [[ -z "$schema" ]]; then echo "dast: no $seed; requests for existing rows will only see 404"; fi

echo "dast: attacking $svc as $user"
rc=0
docker run --rm --network "$net" -v "$out:/zap/wrk:rw,z" -e ZAP_AUTH_HEADER_VALUE="Bearer $token" -e ZAP_AUTH_HEADER_SITE=app \
  "$ZAP_IMAGE" zap-api-scan.py "${what[@]}" -T 4 -z "-silent" -J report.json -r report.html > "$out/zap.log" 2>&1 || rc=$?
[[ -s "$out/report.json" ]] || { tail -15 "$out/zap.log" >&2; echo "dast: ZAP wrote no report (exit $rc)" >&2; exit 2; }
docker logs "$net-app" > "$out/service.log" 2>&1
grep -oE 'Total of [0-9]+ URLs' "$out/zap.log" || true
jq -r '[.site[]?.alerts[]?]|sort_by(-(.riskcode|tonumber))[]|"\(.riskdesc) \(.name) x\(.count)  \(.instances[0].method) \(.instances[0].uri)"' "$out/report.json" | cut -c1-200
# Medium and above, or any server error, counts as a finding
jq -e '[.site[]?.alerts[]?|select((.riskcode|tonumber)>=2 or (.name|test("Server Error|Application Error")))]|length==0' "$out/report.json" >/dev/null || exit 1
