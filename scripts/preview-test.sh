#!/usr/bin/env bash
# The preview (docs/preview.md) in a real browser. It needs no service, only the web app: npm --prefix web run build
#
#   scripts/preview-test.sh [part of a test's name]
#
# What failed is in .factory/e2e/preview/
set -euo pipefail
cd "$(dirname "$0")/.."
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
[[ -f web/.next/standalone/server.js ]] || { echo "preview-test: build the web app first: npm --prefix web run build" >&2; exit 2; }
image="mcr.microsoft.com/playwright:v$(jq -r '.devDependencies["@playwright/test"]' e2e/package.json)-noble"
out=.factory/e2e/preview; site=.factory/e2e/preview-site

# The same three folders as in web/Dockerfile
rm -rf "$out" "$site"; mkdir -p "$out" "$site"
trap 'rm -rf "$site"' EXIT
cp -R web/.next/standalone/. "$site"
cp -R web/.next/static "$site/.next/static"
cp -R web/public "$site/public"

browser=(docker run --rm --init --user "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD/e2e:/e2e:z" -w /e2e)
if [[ e2e/package-lock.json -nt e2e/node_modules/.package-lock.json ]]; then
  "${browser[@]}" "$image" npm ci --no-audit --no-fund --loglevel=error
fi
grep=(); [[ $# -eq 0 ]] || grep=(--grep "$1")
"${browser[@]}" --shm-size 1g -v "$PWD/$site:/web:ro,z" -v "$PWD/.factory/e2e:/results:z" -e RESULTS=/results/preview \
  "$image" node_modules/.bin/playwright test --config preview.config.ts "${grep[@]}"
