#!/usr/bin/env bash
# Fills the local databases with invented patients, practitioners, appointments and a year of visits, with lab
# results, prescriptions, invoices and chats, so there is something to look at. The logins pat.jones and dr.doe
# are linked to two of them.
#
#   scripts/demo-data.sh
#
# Run it after the services have started once: Flyway creates the tables. Dates count from today, and a
# second run changes nothing.
set -euo pipefail
cd "$(dirname "$0")/.."
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"

for file in infra/demo/*.sql; do
  database=$(basename "$file" .sql)
  tables=$(docker exec healthpack-postgres psql -U healthpack -d "$database" -Atc "select count(*) from pg_tables where schemaname = 'public'")
  if [[ $tables -lt 2 ]]; then
    echo "$database: no tables yet, start $database-service once first"
    continue
  fi
  docker exec -i healthpack-postgres psql -q -v ON_ERROR_STOP=1 -1 -U healthpack -d "$database" < "$file"
  echo "$database: loaded"
done
