#!/usr/bin/env bash
# Plays the computer of a laboratory: shows the orders that wait, or reports invented results for one.
#
#   scripts/laboratory.sh                what waits, the most urgent first
#   scripts/laboratory.sh <order-id>     sends results for this order and shows the answer
#   scripts/laboratory.sh <order-id> high   the same with a dangerous potassium, for a metabolic panel
#
# Needs Keycloak, the gateway, lab-service and terminology-service. docs/lab-results.md explains the messages.
set -euo pipefail
gateway="${GATEWAY_URL:-http://localhost:8500}"
keycloak="${KEYCLOAK_ISSUER_URI:-http://localhost:8580/realms/healthpack}"

# The realm file holds this login for local use
token=$(curl -sSf "$keycloak/protocol/openid-connect/token" -d grant_type=client_credentials \
  -d client_id="${LAB_CLIENT_ID:-healthpack-laboratory}" \
  --data-urlencode "client_secret=${LAB_CLIENT_SECRET:-healthpack-laboratory}" | jq -r .access_token)
waiting=$(curl -sSf -H "Authorization: Bearer $token" "$gateway/api/v1/lab-orders/waiting?size=100")

if [[ $# -eq 0 ]]; then
  jq -r '.content[] | "\(.id)  \(.priority)  \(.display)"' <<< "$waiting"
  exit
fi

order=$(jq -c --arg id "$1" '.content[] | select(.id == $id)' <<< "$waiting")
[[ -n "$order" ]] || { echo "No order $1 waits for a result" >&2; exit 1; }

# code, unit, normal range, and a value that is about right
potassium="2823-3|mmol/L|3.5-5.1|$([[ "${2:-}" == high ]] && echo 6.9 || echo 4.2)"; sodium="2951-2|mmol/L|136-145|141"; glucose="2345-7|mg/dL|70-99|104"
creatinine="2160-0|mg/dL|0.6-1.2|0.9"; calcium="17861-6|mg/dL|8.6-10.3|9.4"
code=$(jq -r .code <<< "$order")
case "$code" in
  58410-2) tests=("718-7|g/dL|12.0-16.0|13.4" "6690-2|10*3/uL|4.5-11.0|6.8" "777-3|10*3/uL|150-400|248") ;;
  24331-1) tests=("2093-3|mg/dL|<200|212" "2085-9|mg/dL|>40|52" "2571-8|mg/dL|<150|131") ;;
  24325-3) tests=("1742-6|U/L|7-56|31" "1920-8|U/L|10-40|27" "1975-2|mg/dL|0.1-1.2|0.7") ;;
  24321-2 | 24323-8) tests=("$potassium" "$sodium" "$glucose" "$creatinine" "$calcium") ;;
  4548-4) tests=("4548-4|%|<5.7|6.1") ;;
  *) echo "This script knows no values for $code" >&2; exit 1 ;;
esac

now=$(date +%Y%m%d%H%M%S%z)
message="MSH|^~\\&|LIS|DEMOLAB|LAB-SERVICE|HEALTHPACK|$now||ORU^R01^ORU_R01|$(uuidgen)|P|2.5.1"$'\r'
message+="PID|1||$(jq -r .patientId <<< "$order")^^^HEALTHPACK"$'\r'
message+="OBR|1|$1||$code^^LN|||$now|||||||||||||||$now|||F"$'\r'
line=0
for test in "${tests[@]}"; do
  IFS='|' read -r loinc unit range value <<< "$test"
  message+="OBX|$((++line))|NM|$loinc^^LN||$value|$unit|$range||||F|||$now"$'\r'
done

curl -sS -H "Authorization: Bearer $token" -H "Content-Type: application/hl7-v2" --data-binary "$message" \
  "$gateway/api/v1/lab-results/hl7" | tr '\r' '\n'
