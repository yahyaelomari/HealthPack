#!/usr/bin/env bash
# HealthPack checks. Agents run this before reporting; nobody edits a test or a rule to make it pass.
#
#   scripts/check.sh                         full build, every test (Testcontainers), full static analysis
#   scripts/check.sh clinical-service        the same for one module and what it depends on
#   scripts/check.sh --fast patient-service  compile main and test code, house rules, secrets. No tests
#   scripts/check.sh --changed               modules changed since main, uncommitted work included
#
# One Maven run at a time: parallel workers share target/, so a second run waits for the first.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib.sh; source scripts/stamp.sh
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"   # the docker CLI here points at a dead Docker Desktop socket
use_jdk25

fast=0; changed=0; paths=()
for arg in "$@"; do
  case "$arg" in
    --fast) fast=1 ;;
    --changed) changed=1 ;;
    -h|--help) sed -n 2,9p "$0"; exit 0 ;;
    *) p="$(resolve_module "$arg")" || exit 4; paths+=("$p") ;;
  esac
done
if (( changed )); then
  mapfile -t paths < <(changed_modules)
  (( ${#paths[@]} )) || { echo "check: no changed modules"; exit 0; }
fi
if ! docker info >/dev/null 2>&1; then
  echo "check: Docker is not reachable at $DOCKER_HOST; the scanners and Testcontainers need it" >&2; exit 6
fi

maven_lock
args=(-B -ntp)
(( ${#paths[@]} )) && args+=(-pl "$(IFS=,; echo "${paths[*]}")" -am)
if (( fast )); then
  echo "check: compiling ${paths[*]:-the whole repo} (no tests)"
  ./mvnw "${args[@]}" -q test-compile
  scripts/quality.sh --fast "${paths[@]}"
else
  echo "check: verify ${paths[*]:-the whole repo} (tests included)"
  if (( ${#paths[@]} )); then stamp_begin "${paths[@]}"; else stamp_begin $(all_modules); fi
  # The scanners only read source files, so they run beside the tests; SpotBugs needs the classes and comes after.
  scripts/quality.sh --fast "${paths[@]}" > .factory/quality-fast.txt 2>&1 & scanners=$!
  ./mvnw "${args[@]}" verify || { wait "$scanners" || true; cat .factory/quality-fast.txt; exit 1; }
  rc=0; wait "$scanners" || rc=$?
  cat .factory/quality-fast.txt
  scripts/quality.sh --built "${paths[@]}" || rc=$?
  (( rc == 0 )) || exit "$rc"
  stamp_pass check   # the commit hook looks for this
fi
echo "check: OK"
