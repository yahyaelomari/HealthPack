#!/usr/bin/env bash
# Writes the copies of the services' API descriptions that the web app generates its types from.
#
#   scripts/api-descriptions.sh                      every service that has one
#   scripts/api-descriptions.sh scheduling-service   one or more by name
#
# ApiDescriptionTest in each service fails when its copy is out of date. Needs Docker, like the other tests.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib.sh
use_jdk25
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"

services=("$@")
if [[ ${#services[@]} -eq 0 ]]; then
  mapfile -t services < <(find services -name ApiDescriptionTest.java | cut -d/ -f2 | sort)
fi
modules=$(for service in "${services[@]}"; do resolve_module "$service"; done | paste -sd,)

maven_lock
mkdir -p .factory/logs
log=.factory/logs/api-descriptions.log
if ! ./mvnw -B -ntp -T2 -pl "$modules" -am test -Dtest=ApiDescriptionTest \
  -Dsurefire.failIfNoSpecifiedTests=false -Dhealthpack.write-api-description=true > "$log" 2>&1; then
  grep -E "ERROR\]" "$log" | head -20 >&2
  exit 1
fi
git status --short -- web/openapi
