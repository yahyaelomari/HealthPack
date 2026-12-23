#!/usr/bin/env bash
# A key and a certificate for signing PDFs, to try it out. The clinic vouches for itself here, so a PDF
# reader shows the signature as valid but its owner as unknown. A real installation buys a certificate from
# an authority that PDF readers know. Keep the file and its password out of git.
#
#   scripts/signing-key.sh <new file.p12> [name on the certificate]
set -euo pipefail
file="${1:?usage: scripts/signing-key.sh <new file.p12> [name on the certificate]}"; name="${2:-HealthPack Clinic}"
[[ ! -e "$file" ]] || { echo "signing-key: $file exists already" >&2; exit 1; }
umask 077; dir=$(mktemp -d); trap 'rm -rf "$dir"' EXIT   # readable for this user only
export PASSWORD; PASSWORD=$(openssl rand -hex 24)
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -days 730 -subj "/CN=$name" \
  -addext "keyUsage=critical,digitalSignature,nonRepudiation" -keyout "$dir/key.pem" -out "$dir/certificate.pem" 2>/dev/null
openssl pkcs12 -export -inkey "$dir/key.pem" -in "$dir/certificate.pem" -name signing -passout env:PASSWORD -out "$file"
echo "PDF_SIGNING_KEYSTORE=$(realpath "$file")"
echo "PDF_SIGNING_PASSWORD=$PASSWORD"
