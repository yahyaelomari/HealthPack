#!/usr/bin/env bash
# A key pair for messages in the browser (web push). Run it once per installation, keep the private key
# out of git, and give both lines to notification-service as environment variables. A new pair means that
# every browser has to subscribe again.
#
#   scripts/vapid-keys.sh
set -euo pipefail
der=$(mktemp); trap 'rm -f "$der"' EXIT   # mktemp makes it readable for this user only
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 2>/dev/null | openssl pkcs8 -topk8 -nocrypt -outform DER -out "$der"
# The last 65 bytes of the public key are the point itself, which is the form browsers want
echo "VAPID_PUBLIC_KEY=$(openssl pkey -inform DER -in "$der" -pubout -outform DER | tail -c 65 | base64 -w0 | tr '+/' '-_' | tr -d '=')"
echo "VAPID_PRIVATE_KEY=$(base64 -w0 < "$der")"
