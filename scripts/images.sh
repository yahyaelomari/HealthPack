#!/usr/bin/env bash
# Container images: one per finished service, all from infra/Dockerfile.
#
#   scripts/images.sh [service...]          package and build (default: every finished service)
#   scripts/images.sh --push [service...]   build, then push to GitHub's registry. CI does this on main
#
# Tags: healthpack/<service>:local, and for a push ghcr.io/<owner>/healthpack/<service>:<commit> and :latest.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib.sh
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
FINISHED=(edge-gateway identity-service patient-service scheduling-service clinical-service notification-service document-service)

push=""; [[ "${1:-}" == --push ]] && { push=1; shift; }
services=("$@"); [[ $# -gt 0 ]] || services=("${FINISHED[@]}")
modules=$(printf 'services/%s,' "${services[@]}")

# GitHub creates a package at the first push of a new service, refuses that push and accepts the next one
push_image() {
  for wait in 5 15 0; do
    docker push -q "$1" && return
    echo "images: $1 was refused" >&2; sleep "$wait"
  done
  return 1
}

use_jdk25
( maven_lock; ./mvnw -B -ntp -q -pl "${modules%,}" -am package -DskipTests )
commit=$(git rev-parse --short=12 HEAD)
for service in "${services[@]}"; do
  docker build -q -f infra/Dockerfile --build-arg SERVICE="$service" -t "healthpack/$service:local" \
    --label org.opencontainers.image.source=https://github.com/yahyaelomari/HealthPack \
    --label org.opencontainers.image.revision="$commit" . >/dev/null
  echo "images: healthpack/$service:local $(docker image inspect -f '{{.Size}}' "healthpack/$service:local" | numfmt --to=iec)"
  [[ -n $push ]] || continue
  for tag in "$commit" latest; do
    docker tag "healthpack/$service:local" "ghcr.io/${GITHUB_REPOSITORY_OWNER:?}/healthpack/$service:$tag"
    push_image "ghcr.io/$GITHUB_REPOSITORY_OWNER/healthpack/$service:$tag"
  done
done
