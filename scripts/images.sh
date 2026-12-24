#!/usr/bin/env bash
# Container images: one per finished service, all from infra/Dockerfile, and the web app from web/Dockerfile.
#
#   scripts/images.sh [service|web ...]     package and build (default: everything that is finished)
#   scripts/images.sh --push [service...]   sends the images that are built to GitHub's registry. CI does this on main,
#                                           after scripts/e2e.sh has used the same ones
#
# Tags: healthpack/<service>:local, and for a push ghcr.io/<owner>/healthpack/<service>:<commit> and :latest.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib.sh
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
FINISHED=(edge-gateway identity-service patient-service scheduling-service clinical-service notification-service document-service audit-service terminology-service lab-service pharmacy-service billing-service chat-service ai-service bff-graphql web)

push=""; [[ "${1:-}" == --push ]] && { push=1; shift; }
services=("$@"); [[ $# -gt 0 ]] || services=("${FINISHED[@]}")
modules=""
for service in "${services[@]}"; do [[ $service == web ]] || modules+="services/$service,"; done

# GitHub creates a package at the first push of a new service, refuses that push and accepts the next one
push_image() {
  for wait in 5 15 0; do
    docker push -q "$1" && return
    echo "images: $1 was refused" >&2; sleep "$wait"
  done
  return 1
}

commit=$(git rev-parse --short=12 HEAD)
if [[ -n $push ]]; then
  for service in "${services[@]}"; do
    [[ "$(docker image inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "healthpack/$service:local")" == "$commit" ]] ||
      { echo "images: healthpack/$service:local is not from $commit" >&2; exit 1; }
  done
  # First all of them under their commit. If this stops halfway, "latest" is still the version before, as a whole
  for tag in "$commit" latest; do
    for service in "${services[@]}"; do
      docker tag "healthpack/$service:local" "ghcr.io/${GITHUB_REPOSITORY_OWNER:?}/healthpack/$service:$tag"
      push_image "ghcr.io/$GITHUB_REPOSITORY_OWNER/healthpack/$service:$tag"
    done
  done
  exit
fi

# An editor's Java extension compiles into the same target folders, also while Maven packs them, and its unfinished
# classes would end up in the image. So on a developer's computer this happens in a copy. The first time takes longer
if [[ -z "${CI:-}" ]]; then
  copy="${XDG_CACHE_HOME:-$HOME/.cache}/healthpack/images"; mkdir -p "$copy"
  rsync -a --delete --exclude=/.git --exclude=/.factory --exclude=target/ --exclude=node_modules/ --exclude=.next/ \
    --exclude='.env' --exclude='.env.*' ./ "$copy/"
fi
if [[ -n $modules ]]; then
  use_jdk25
  # shellcheck disable=SC2086   # several folders
  ( maven_lock; cd "${copy:-.}"; forget_jars ${modules//,/ }; ./mvnw -B -ntp -q -T1C -pl "${modules%,}" -am package -DskipTests )
fi
cd "${copy:-.}"
for service in "${services[@]}"; do
  source=(-f infra/Dockerfile --build-arg SERVICE="$service" .)
  [[ $service == web ]] && source=(web)
  docker build -q -t "healthpack/$service:local" \
    --label org.opencontainers.image.source=https://github.com/yahyaelomari/HealthPack \
    --label org.opencontainers.image.revision="$commit" "${source[@]}" >/dev/null
  echo "images: healthpack/$service:local $(docker image inspect -f '{{.Size}}' "healthpack/$service:local" | numfmt --to=iec)"
done
