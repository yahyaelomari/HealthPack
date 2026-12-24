#!/usr/bin/env bash
# Proves that a backup can be restored: takes one, destroys data, puts it back. Only PostgreSQL and a storage run, so it
# takes less than a minute. Called by scripts/production.sh try-backup, and by CI.
set -euo pipefail
cd "$(dirname "$0")"
project=healthpack-try-backup; here=generated/try-backup; failed=0; demo=../../services/patient-service/src/main/resources/db/migration
[[ ! -e "$here" ]] || rm -r "$here"
mkdir -p generated; chmod 700 generated
../../scripts/production.sh settings-to "$here" healthpack.test nobody@healthpack.test
cat >> "$here/settings" <<END
REALM=./$here/realm
BACKUP_ENDPOINT=http://127.0.0.1:19005
BACKUP_BUCKET=backups
BACKUP_ACCESS_KEY=try-storage
BACKUP_SECRET_KEY=try-storage-secret
END
export COMPOSE_ARGUMENTS="-p $project -f compose.yaml -f try.compose.yaml --env-file $here/settings"
# shellcheck disable=SC2086
compose() { docker compose $COMPOSE_ARGUMENTS "$@"; }
remove() {
  docker rm -f "$project-storage" > /dev/null 2>&1 || true
  compose down -v --remove-orphans -t 5 > /dev/null 2>&1 || true
  docker volume ls -q --filter "name=^${project}_" | xargs -r docker volume rm > /dev/null 2>&1 || true
  rm -rf "$here"
}
trap remove EXIT
check() { local what="$1"; shift; if "$@" > "$here/last.log" 2>&1; then echo "  ok    $what"; else echo "  FAIL  $what"; tail -4 "$here/last.log"; failed=1; fi; }
refused() { ! "$@"; }
is() { [[ "$2" == "$1" ]] || { echo "expected $1, got $2"; false; }; }
sql() { compose exec -T postgres psql -v ON_ERROR_STOP=1 -q -U postgres -d "$1" -At; }
patients() { sql patient <<< 'select count(*) from patient'; }
storage() { docker exec "$project-storage" "$@"; }

docker run -d --name "$project-storage" -p 127.0.0.1:19005:9000 -e MINIO_ROOT_USER=try-storage \
  -e MINIO_ROOT_PASSWORD=try-storage-secret bitnamilegacy/minio:latest > /dev/null
compose up -d --wait --quiet-pull postgres > /dev/null 2>&1
cat "$demo"/V*.sql ../demo/patient.sql | sql patient
for _ in $(seq 30); do storage mc alias set here http://localhost:9000 try-storage try-storage-secret > /dev/null 2>&1 && break; sleep 0.5; done
storage mc mb --quiet here/backups > /dev/null
before=$(patients)
no_demo() { grep "there are $before patients on this server" <<< "$(./demo.sh 2>&1)"; }

check "a server with patients can't become a demo" no_demo
check "and still has them" is "$before" "$(patients)"
check "a backup is taken" ./backup.sh take "$here"
file=$(ls "$here"/backups/*.backup); key=$here/backup-private.asc
check "its copy in the storage is complete" is "$(stat -c %s "$file")" "$(storage mc stat --json "here/backups/$(basename "$file")" | jq .size)"
check "nobody reads names in it" refused grep -aq Petrova "$file"
head -c $(($(stat -c %s "$file") / 2)) "$file" > "$here/half.backup"
mkdir -p "$here/other"; ./backup.sh keys "$here/other"
# Three at the same time: each has a database of its own
./backup.sh check "$file" "$key" > "$here/whole.log" 2>&1 & whole=$!
./backup.sh check "$here/half.backup" "$key" > "$here/half.log" 2>&1 & half=$!
./backup.sh check "$file" "$here/other/backup-private.asc" > "$here/other.log" 2>&1 & other=$!
check "it can be restored, and every table read" wait $whole
check "that check saw the patients" grep -Eq "^  patient: [0-9]+ tables, [1-9][0-9]* rows" "$here/whole.log"
check "half a backup is refused" refused wait $half
check "another key can't read it" refused wait $other

sql patient <<< 'delete from patient' ; sql postgres <<< 'drop database clinical'
check "the data is gone" is 0 "$(patients)"
check "without a clear yes nothing happens" refused ./backup.sh restore "$file" "$key" <<< yes
check "a broken backup changes nothing" refused ./backup.sh restore "$here/half.backup" "$key" <<< REPLACE
check "the backup replaces the databases" ./backup.sh restore "$file" "$key" <<< REPLACE
check "all $before patients are back" is "$before" "$(patients)"
check "a dropped database is back" sql clinical <<< 'select 1'
sleep 1; check "it can be restored a second time" ./backup.sh restore "$file" "$key" <<< REPLACE
check "and both times what was there before is kept" is 2 "$(docker volume ls -q --filter "name=^${project}_.*-before-" | wc -l)"
password=$(sed -n 's/^DB_PASSWORD_PATIENT=//p' "$here/settings")
check "a service can log in as before" compose exec -T -e PGPASSWORD="$password" postgres psql -h 127.0.0.1 -U patient -d patient -Atc 'select 1'
exit $failed
