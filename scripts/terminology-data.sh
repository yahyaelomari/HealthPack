#!/usr/bin/env bash
# Loads all of ICD-10-CM (75,000 diagnoses) and RxNorm (12,000 drugs) into terminology-service's local database.
# Without it, the service knows the 271 codes that its migrations bring.
#
#   scripts/terminology-data.sh [icd10|rxnorm]     both, when nothing is named
#
# Both are free and need no login: ICD-10-CM comes from the CDC, RxNorm's prescribable content from the NLM (75 MB).
# Run it after terminology-service has started once: Flyway creates the tables. A second run brings a newer release:
# it adds what is new and marks withdrawn codes. LOINC needs a free account, so only the starter codes are here.
#
# Settings: ICD10_YEAR and RXNORM_DATE choose the release, TERMINOLOGY_DB_CONTAINER the database.
set -euo pipefail
cd "$(dirname "$0")/.."
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
ICD10_YEAR="${ICD10_YEAR:-2027}"
RXNORM_DATE="${RXNORM_DATE:-12072026}"
container="${TERMINOLOGY_DB_CONTAINER:-healthpack-postgres}"
cache=.factory/terminology; mkdir -p "$cache"

database() { docker exec -i "$container" psql -q -v ON_ERROR_STOP=1 -U healthpack -d terminology "$@"; }

download() {   # url, file. Goes on where an earlier try stopped
  [[ -f "$cache/$2" ]] && return
  echo "downloading $2"
  curl -fL --progress-bar --retry 3 -C - -o "$cache/$2.part" "$1"
  mv "$cache/$2.part" "$cache/$2"
}

load() {   # system, a file with codes, a file with ingredients. Tab-separated, in the format of COPY
  {
    echo "CREATE TEMP TABLE incoming (code varchar(32) PRIMARY KEY, category varchar(16), display text) ON COMMIT DROP;"
    echo "CREATE TEMP TABLE incoming_ingredient (drug varchar(32), ingredient varchar(32)) ON COMMIT DROP;"
    echo "COPY incoming FROM stdin;"; cat "$2"; echo '\.'
    echo "COPY incoming_ingredient FROM stdin;"; cat "$3"; echo '\.'
    cat infra/terminology/load.sql
  } | database -At -1 -v system="$1"
}

icd10() {
  local zip="icd10cm-$ICD10_YEAR.zip" codes="$cache/icd10.tsv"
  download "https://ftp.cdc.gov/pub/Health_Statistics/NCHS/Publications/ICD10CM/$ICD10_YEAR/icd10cm-code-descriptions-$ICD10_YEAR.zip" "$zip"
  # "E119    Type 2 diabetes...": the code without its dot, padded to 8 characters
  unzip -p "$cache/$zip" "*icd10cm-codes-$ICD10_YEAR.txt" | tr -d '\r' | awk '{
    code = $1; if (length(code) > 3) code = substr(code, 1, 3) "." substr(code, 4)
    print code "\tDIAGNOSIS\t" substr($0, 9) }' > "$codes"
  load ICD10CM "$codes" /dev/null
}

rxnorm() {
  local zip="rxnorm-$RXNORM_DATE.zip" codes="$cache/rxnorm.tsv" ingredients="$cache/rxnorm-ingredients.tsv"
  download "https://download.nlm.nih.gov/rxnorm/RxNorm_full_prescribe_$RXNORM_DATE.zip" "$zip"
  # Fields: 1 the code, 12 the source, 13 the kind of name, 15 the name. SCD is a drug with strength and form, IN an ingredient
  unzip -p "$cache/$zip" rrf/RXNCONSO.RRF | awk -F'|' -v OFS='\t' '
    $12 == "RXNORM" && $13 == "SCD" { print $1, "DRUG", $15 }
    $12 == "RXNORM" && $13 == "IN"  { print $1, "INGREDIENT", $15 }' > "$codes"
  # A drug consists of components (SCDC), and each component has an ingredient. Fields: 1 the part, 5 the whole, 8 how
  unzip -p "$cache/$zip" rrf/RXNREL.RRF | awk -F'|' -v OFS='\t' '
    NR == FNR { kind[$1] = $2; next }
    $1 == "" || $5 == "" { next }
    $8 == "consists_of" && kind[$5] == "DRUG" { drug[++n] = $5; part[n] = $1 }
    $8 == "has_ingredient" && kind[$1] == "INGREDIENT" { of[$5] = of[$5] " " $1 }
    END { for (i = 1; i <= n; i++) { m = split(of[part[i]], found, " "); for (j = 1; j <= m; j++) print drug[i], found[j] } }
  ' <(awk -F'\t' -v OFS='|' '{ print $1, $2 }' "$codes") - | sort -u > "$ingredients"
  load RXNORM "$codes" "$ingredients"
}

[[ "$(database -Atc "SELECT to_regclass('concept') IS NOT NULL" 2>/dev/null)" == t ]] \
  || { echo "terminology: no tables yet, start terminology-service once first" >&2; exit 1; }
case "${1:-all}" in
  icd10) icd10 ;;
  rxnorm) rxnorm ;;
  all) icd10; rxnorm ;;
  *) sed -n 2,13p "$0"; exit 2 ;;
esac
