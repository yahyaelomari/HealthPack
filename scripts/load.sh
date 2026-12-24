#!/usr/bin/env bash
# Load tests: a busy morning in the clinic with one and with two copies of the services that carry it, a hundred people
# who want the same time, and a copy that stops in the middle. docs/load-tests.md explains it and has the numbers.
#
#   scripts/load.sh                       starts the setup, measures everything, removes the setup again
#   scripts/load.sh --running [part...]   uses a setup that is up already (scripts/production.sh try keep). Parts:
#                                         one two race stop jobs. Without any, all of them in this order
#
# LOAD_SETTINGS=<file> puts one more Compose file on top, to try a setting before it goes into the services.
# Needs the images of scripts/images.sh and 12 GB of free memory. Exit 1 when the race or the jobs went wrong, or a
# container fell over; how fast something was never fails it. What JMeter wrote is in .factory/load/
set -euo pipefail
cd "$(dirname "$0")/.."
source quality/images.env
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
JMETER_IMAGE=alpine/jmeter@sha256:baaf23d98e64f4779ff55f850ef77561b71f8e3d681685595181fd8659782812   # 5.6.3
project=healthpack-try; here=infra/production/generated/try; out=.factory/load; failed=0
running=""; [[ "${1:-}" != --running ]] || { running=1; shift; }
[[ -n "$running" || $# -eq 0 ]] || { sed -n 2,13p "$0"; exit 2; }
parts=("$@"); [[ $# -gt 0 ]] || parts=(one two race stop jobs)
for part in "${parts[@]}"; do
  [[ " one two race stop jobs " == *" $part "* ]] || { echo "load: what is $part?" >&2; exit 2; }
done
# People, and how long they wait between two clicks: at least the first number, at most both together
PATIENTS=50; PRACTITIONERS=20; CROWD=100; ROUNDS=10
PAUSE_LEAST=${PAUSE_LEAST:-250}; PAUSE_MORE=${PAUSE_MORE:-500}   # milliseconds
ARRIVE=10; SECONDS_MEASURED=${SECONDS_MEASURED:-60}; WARM_UP=${WARM_UP:-45}
SCALED=(edge-gateway identity-service patient-service scheduling-service bff-graphql)
# This load never asks them, and their memory is needed for the second copies
NOT_NEEDED=(caddy web chat-service ai-service billing-service document-service terminology-service)

containers() { docker ps -aq --filter "label=com.docker.compose.project=$project"; }
free_gb() { awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo; }
clean() {
  [[ -z "${watcher:-}" ]] || kill "$watcher" 2> /dev/null || true
  docker rm -f healthpack-load-curl healthpack-load-jmeter > /dev/null 2>&1 || true
  rm -rf "$out/people"   # the logins
  if [[ -z "$running" ]]; then
    docker compose -p "$project" down -v --remove-orphans -t 5 > /dev/null 2>&1 || true
    rm -rf "$here"
  fi
}
if [[ -z "$running" ]]; then
  [[ -z "$(containers)" ]] || { echo "load: the setup is up already. Use --running, or remove it" >&2; exit 2; }
  (( $(free_gb) >= 12 )) || { echo "load: this needs 12 GB of free memory, and there are $(free_gb)" >&2; exit 2; }
  trap clean EXIT
  scripts/production.sh try keep
fi
[[ -n "$(containers)" ]] || { echo "load: no setup is up. scripts/production.sh try keep starts it" >&2; exit 2; }
trap clean EXIT
rm -rf "$out"; mkdir -p "$out/people"; chmod 700 "$out"

# A computer without memory stops answering. Then the setup goes first
( while sleep 3; do
    (( $(free_gb) >= 3 )) && continue
    echo "load: less than 3 GB of memory is free, so this stops here" >&2
    # shellcheck disable=SC2046   # several containers
    docker kill $(containers) healthpack-load-jmeter > /dev/null 2>&1; break
  done ) & watcher=$!

extra=(); [[ -z "${LOAD_SETTINGS:-}" ]] || extra=(-f "$(realpath "$LOAD_SETTINGS")")
compose() { # copies, then what docker compose should do
  local copies="$1"; shift
  ( cd infra/production && COPIES="$copies" docker compose -p "$project" -f compose.yaml -f try.compose.yaml \
      -f ../../quality/load/compose.yaml "${extra[@]}" --env-file generated/try/settings "$@" )
}
sql() { docker exec -i -e PGOPTIONS='-c client_min_messages=warning' "$project-postgres-1" psql -q -v ON_ERROR_STOP=1 -U postgres -d "$1" -At "${@:2}"; }
setting() { sed -n "s/^$1=//p" "$here/settings" | tail -1; }
# The containers of one service that run, by name. The number at the end of the only one can be 2, after 1 was stopped
running_of() { docker ps --filter "label=com.docker.compose.project=$project" --filter "label=com.docker.compose.service=$1" --format '{{.Names}}' | sort; }
copies_of() { running_of "$1" | wc -l; }
now() { date +%s%3N; }
zone=$(setting CLINIC_TIME_ZONE)

# ---- The clinic: invented people, and who may log in as whom ----
echo "Preparing"
for name in "${NOT_NEEDED[@]}"; do docker stop "$project-$name-1"; done > /dev/null
[[ -z "${LOAD_SETTINGS:-}" ]] || compose "$(copies_of scheduling-service)" up -d --no-deps --wait "${SCALED[@]}" > "$out/settings.log" 2>&1
for file in quality/load/data/*.sql; do
  sql "$(basename "$file" .sql)" -v zone="$zone" -1 < "$file"
  sql "$(basename "$file" .sql)" -c 'ANALYZE'
done

run=$(openssl rand -hex 3); password=$(openssl rand -hex 12)
kcadm() { # what to do; it reads from stdin
  docker exec -i "$project-keycloak-1" sh -c '
    cd /opt/keycloak/bin
    ./kcadm.sh config credentials --config /tmp/kcadm --server http://localhost:8080 --realm master \
      --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" 2> /dev/null
    ./kcadm.sh "$@" --config /tmp/kcadm -r healthpack' sh "$@"
}
# The web app's client gives nobody a token for a password. This one does, for an hour, and exists only in this Keycloak
PASSWORD="$password" jq -n --arg run "$run" --argjson patients "$CROWD" --argjson practitioners "$PRACTITIONERS" '
  def user($name; $role): {username: "\($name).\($run)", email: "\($name).\($run)@load.example", emailVerified: true,
    enabled: true, firstName: "Load", lastName: $name, realmRoles: [$role],
    credentials: [{type: "password", value: env.PASSWORD}]};
  {ifResourceExists: "FAIL",
   clients: [{clientId: "healthpack-load-\($run)", publicClient: true, standardFlowEnabled: false,
     directAccessGrantsEnabled: true, fullScopeAllowed: true, attributes: {"access.token.lifespan": "3600"},
     defaultClientScopes: ["web-origins", "acr", "roles", "profile", "basic", "email"]}],
   users: [user("admin"; "ADMIN"), (range($patients) | user("patient\(. + 10001)"; "PATIENT")),
     (range($practitioners) | user("practitioner\(. + 101)"; "PRACTITIONER"))]}' |
  kcadm create partialImport -f - > "$out/people/import.log" 2>&1 || { cat "$out/people/import.log" >&2; exit 1; }

docker rm -f healthpack-load-curl > /dev/null 2>&1 || true
docker run -d --name healthpack-load-curl --network "${project}_inside" --entrypoint sleep "$CURL_IMAGE" infinity > /dev/null
{ echo admin; seq -f 'patient%.0f' 10001 $((10000 + CROWD)); seq -f 'practitioner%.0f' 101 $((100 + PRACTITIONERS)); } |
  docker exec -i -e PASSWORD="$password" -e RUN="$run" healthpack-load-curl xargs -P 6 -I{} sh -c '
    curl -s -m 30 -d grant_type=password -d "client_id=healthpack-load-$RUN" -d "username=$1.$RUN" -d "password=$PASSWORD" \
      http://keycloak:8080/realms/healthpack/protocol/openid-connect/token | sed "s/^/$1 /;s/\$/\n/"' sh {} |
  jq -R 'select(length > 0) | capture("^(?<name>[a-z]+)(?<number>[0-9]*) (?<answer>.*)$")
    | {name, number, token: (.answer | fromjson | .access_token)}
    | .subject = (.token | split(".")[1] | gsub("-"; "+") | gsub("_"; "/") | . + "==="[0:((4 - length % 4) % 4)] | @base64d | fromjson | .sub)
    | .id = {patient: "bbbbbbbb-2000-4000-8000-0000000\(.number)", practitioner: "cccccccc-2000-4000-8000-000000000\(.number)"}[.name]' |
  jq -s 'sort_by(.number)' > "$out/people/logins.json"
[[ $(jq length "$out/people/logins.json") == $((CROWD + PRACTITIONERS + 1)) ]] || { echo "load: not everybody could log in" >&2; exit 1; }
admin=$(jq -r '.[] | select(.name == "admin") | .token' "$out/people/logins.json")
{ echo "DELETE FROM user_link WHERE target_id::text ~ '^(bbbbbbbb|cccccccc)-2000-';"
  jq -r '.[] | select(.id) | "INSERT INTO user_link (id, subject, link_type, target_id) VALUES (gen_random_uuid(), '\''\(.subject)'\'', '\''\(.name | ascii_upcase)'\'', '\''\(.id)'\'');"' "$out/people/logins.json"
} | sql identity -1

# The question that the web app asks for a patient's page, as a JSON text
sed -n '/^const RECORD = graphql(`$/,/^`);$/p' web/src/lib/record.ts | sed '1d;$d' | jq -Rs . > "$out/people/record.json"
grep -q 'patient(id: \$id)' "$out/people/record.json" || { echo "load: web/src/lib/record.ts has another query now" >&2; exit 1; }

began=$(sql scheduling -c "SELECT to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.US\"Z\"')")

# ---- How it is measured ----
ask() { # path of a service inside, from an administrator
  docker exec healthpack-load-curl curl -s -m 120 -H "Authorization: Bearer $admin" "$@"
}
people() { # half of them use the first copy of the gateway and half the second: JMeter alone would stay with one
  local kind
  for kind in patient practitioner; do
    jq -r --arg kind "$kind" --arg gateways "$(running_of edge-gateway)" '($gateways | split("\n")) as $gateways
      | [.[] | select(.name == $kind)] | to_entries[]
      | "\($gateways[.key % ($gateways | length)]),\(.value.token),\(.value.id)"' "$out/people/logins.json" > "$out/people/${kind}s.csv"
  done
}
jmeter() { # plan, name of the result, settings
  local plan="$1" name="$2"; shift 2
  people
  docker run --rm --name healthpack-load-jmeter --network "${project}_inside" --memory 1g --user "$(id -u):$(id -g)" \
    -e HOME=/tmp -e JVM_ARGS="-Xms512m -Xmx512m -Duser.home=/tmp" -v "$PWD/quality/load:/plans:ro,z" -v "$PWD/$out:/run:z" \
    --entrypoint jmeter "$JMETER_IMAGE" -n -t "/plans/$plan.jmx" -l "/run/$name.csv" -j "/run/$name.log" "$@" > "$out/$name.out" 2>&1 ||
    { tail -5 "$out/$name.out" >&2; exit 1; }
}
morning() { # name of the result, seconds
  jmeter morning "$1" -Jpatients="$PATIENTS" -Jpractitioners="$PRACTITIONERS" -Jarrive="$ARRIVE" -Jseconds="$2" \
    -Jpause_least="$PAUSE_LEAST" -Jpause_more="$PAUSE_MORE" -Jtoday="$(TZ="$zone" date +%F)"
}
counts() { # how many calls each copy has answered since it started
  local line service port kind metric name
  for line in edge-gateway:8500:REST bff-graphql:8509:REST scheduling-service:8503:REST scheduling-service:8503:gRPC \
      patient-service:8502:gRPC identity-service:8501:gRPC; do
    IFS=: read -r service port kind <<< "$line"
    metric=http.server.requests; [[ $kind == REST ]] || metric=grpc.server
    for name in $(running_of "$service"); do
      ask "http://$name:$port/actuator/metrics/$metric" |
        jq -r --arg what "$service $kind ${name##*-}" '"\($what) \(.measurements[]? | select(.statistic == "COUNT") | .value)"' 2> /dev/null || true
    done
  done
}
busy() { # who needs the processor in the middle of a measurement
  docker stats --no-stream --format '{{.Name}} {{.CPUPerc}}' | grep -E "^($project|healthpack-load)" | tr -d % |
    sed -E "s/^($project|healthpack-load)-//;s/-[0-9]+ / /" |
    awk -v cores="$(nproc)" '{use[$1] += $2; all += $2} END {for (name in use) printf "%.1f %s\n", use[name] / 100, name; printf "%.1f of %d cores\n", all / 100, cores}' |
    sort -rn | head -8 | paste -sd, | sed 's/,/, /g'
}
copies() { # how many from now on
  echo "Starting copies until there are $1 of each"
  compose "$1" up -d --no-deps --no-recreate --wait --wait-timeout 300 "${SCALED[@]}" > "$out/copies.log" 2>&1 ||
    { tail -5 "$out/copies.log" >&2; exit 1; }
}
measured() { # name of the result: a morning, with who answered and who was busy
  counts > "$out/$1.before"
  ( sleep $((ARRIVE + SECONDS_MEASURED / 2)); busy > "$out/$1.busy" ) &
  morning "$1" $((ARRIVE + SECONDS_MEASURED))
  counts > "$out/$1.after"
  python3 -I quality/load/report.py morning "$out/$1.csv" "$ARRIVE" "$SECONDS_MEASURED"
  echo "  Busy: $(cat "$out/$1.busy")"
}

one() {
  (( $(copies_of scheduling-service) == 1 )) || copies 1
  morning warm-up "$WARM_UP"
  echo; echo "A morning with one copy: $PATIENTS patients, $PRACTITIONERS practitioners, $SECONDS_MEASURED seconds"
  measured one
}
two() {
  # Somebody adds a copy because it is busy, so the load goes on meanwhile. After a break every connection would be a
  # new one, and it would look as if the calls spread by themselves
  if (( $(copies_of scheduling-service) != 2 )); then
    ( morning joining 600 ) > /dev/null 2>&1 &
    sleep 15
    copies 2
    sleep "$WARM_UP"
    docker rm -f healthpack-load-jmeter > /dev/null; wait $! || true
  fi
  echo; echo "The same morning with two copies of: ${SCALED[*]}"
  measured two
  echo "  Who answered:"; python3 -I quality/load/report.py spread "$out/two.before" "$out/two.after"
  echo "  Database connections: $(sql postgres -c "SELECT string_agg(usename || ' ' || open, ', ' ORDER BY open DESC, usename) || '. All: ' || sum(open) || ' of ' || current_setting('max_connections') FROM (SELECT usename, count(*) AS open FROM pg_stat_activity WHERE usename IS NOT NULL GROUP BY usename) AS logins")"
}
race() {
  local first
  # A day that nobody has booked anything on yet, also when this runs again
  first=$(sql scheduling -c "
    SELECT to_char(((now() AT TIME ZONE '$zone')::date + 100 + count(DISTINCT slot_start::date)::int + time '09:00') AT TIME ZONE '$zone' AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"')
    FROM appointment WHERE practitioner_id = 'cccccccc-2000-4000-8000-000000000102' AND slot_start > now() + interval '99 days'")
  counts > "$out/race.before"
  jmeter race race -Jpeople="$CROWD" -Jrounds="$ROUNDS" -Jfirst="$first"
  counts > "$out/race.after"
  echo; echo "The race: $CROWD people want the same time at the same moment, $(copies_of scheduling-service) copies"
  python3 -I quality/load/report.py race "$out/race.csv" "$CROWD" || failed=1
  python3 -I quality/load/report.py spread "$out/race.before" "$out/race.after" | grep 'scheduling-service  *REST' || true
}
stop() {
  local older after=$((ARRIVE + SECONDS_MEASURED / 3))
  (( $(copies_of scheduling-service) == 2 )) || { copies 2; morning warm-up "$WARM_UP"; }   # when only this part runs
  older=$(running_of scheduling-service | head -1)
  echo; echo "The same morning, and after $((after - ARRIVE)) seconds the older copy of scheduling-service is stopped"
  ( sleep $((after + 2)); now; docker stop "$older" > /dev/null; now ) > "$out/stop.times" &
  morning stop $((ARRIVE + SECONDS_MEASURED))
  wait $!
  python3 -I quality/load/report.py morning "$out/stop.csv" "$ARRIVE" "$SECONDS_MEASURED"
  # shellcheck disable=SC2046   # two numbers
  python3 -I quality/load/report.py outage "$out/stop.csv" $(cat "$out/stop.times")
}
jobs_ran() {
  local tries copy names="" booked found
  echo; echo "What the bookings left behind"
  for tries in $(seq 60); do
    [[ $(sql scheduling -c 'SELECT (SELECT count(*) FROM outbox_event) + (SELECT count(*) FROM outbox_message)') != 0 ]] || break
    sleep 1
  done
  (( tries < 60 )) || { echo "  FAIL  facts or messages still wait in the outbox after a minute"; failed=1; }
  sql scheduling -c "SELECT id FROM appointment WHERE created_at >= '$began' AND id::text NOT LIKE 'dddddddd-2000-%'" > "$out/appointments.txt"
  # The broker's own settings would give this small tool half a gigabyte
  docker exec -e KAFKA_HEAP_OPTS=-Xmx128m "$project-kafka-1" /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
    --topic healthpack.appointments --from-beginning --timeout-ms 8000 2> /dev/null |
    jq -c --arg began "$began" 'select(.time >= $began) | {id, type, subject}' > "$out/facts.txt"
  if python3 -I quality/load/report.py facts "$out/facts.txt" "$out/appointments.txt"; then echo "  ok    each booking is a fact in Kafka, once"
  else echo "  FAIL  bookings and facts don't match"; failed=1; fi

  for copy in $(docker ps -aq --filter "label=com.docker.compose.project=$project" --filter "label=com.docker.compose.service=scheduling-service"); do
    names+="WHEN '$(docker inspect -f '{{.Config.Hostname}}' "$copy")' THEN '$(docker inspect -f '{{index .Config.Labels "com.docker.compose.container-number"}}' "$copy")' "
  done
  sql scheduling -F ' ' -c "
    SELECT '  ' || rpad(name, 23) || string_agg('copy ' || copy || ': ' || runs || ' times', ', ' ORDER BY copy)
    FROM (SELECT name, CASE copy $names ELSE copy END AS copy, count(*) AS runs FROM load_job_run WHERE began >= '$began'::timestamp GROUP BY 1, 2) AS ran
    GROUP BY name ORDER BY name"
  found=$(sql scheduling -c "SELECT count(*) FROM (SELECT began, lag(ended) OVER (PARTITION BY name ORDER BY number) AS before FROM load_job_run) AS runs WHERE began < before")
  if [[ $found == 0 ]]; then echo "  ok    no job ran on two copies at the same time"
  else echo "  FAIL  $found times a job began before the one before it had ended"; failed=1; fi

  booked=$(wc -l < "$out/appointments.txt")
  for tries in $(seq 60); do
    found=$(sql audit -c "SELECT count(DISTINCT subject) FROM audit_entry WHERE type = 'appointment.booked' AND occurred_at >= '$began'")
    (( found < booked )) || break
    sleep 1
  done
  ask -X POST "http://$(running_of edge-gateway | head -1):8500/api/v1/audit/verification" > "$out/audit.json"
  if [[ $found == "$booked" && $(jq -r .intact "$out/audit.json") == true ]]; then
    echo "  ok    the audit log has all $booked bookings, and its $(jq .entries "$out/audit.json") entries are intact"
  else echo "  FAIL  the audit log has $found of $booked bookings, and says: $(jq -c '{intact, problem}' "$out/audit.json")"; failed=1; fi
}

survived() { # nobody was killed for using too much memory, or fell over. Docker starts such a container again, and it looks fine
  local again
  # shellcheck disable=SC2046   # several containers
  again=$(docker inspect -f '{{.RestartCount}} {{.Name}}' $(containers) | sed -n "/^0 /d;s|/$project-||p")
  echo; [[ -n "$again" ]] || { echo "  ok    every container ran through"; return; }
  echo "  FAIL  started again by Docker, how often and which:"; sed 's/^/          /' <<< "$again"; failed=1
}

for part in "${parts[@]}"; do
  case "$part" in jobs) jobs_ran ;; *) "$part" ;; esac
done
survived
exit $failed
