#!/usr/bin/env bash
# Static analysis: SAST, secrets, vulnerable dependencies, house rules, formatting.
#
#   scripts/quality.sh                      whole repo
#   scripts/quality.sh clinical-service     one or more modules
#   scripts/quality.sh --changed            modules changed since main, uncommitted work included
#   scripts/quality.sh --fast [modules]     house rules, Semgrep packs and secrets only (seconds)
#   scripts/quality.sh --built [modules]    the rest: SpotBugs, formatting, vulnerable dependencies (check.sh uses this)
#   scripts/quality.sh --deps               vulnerable dependencies only
#   scripts/quality.sh --format             format Java files that are new since main
#   scripts/quality.sh --test-rules         test the house Semgrep rules
#
# Exit: 0 clean, 1 findings, 2 a tool failed (never read that as clean). Details: .factory/quality/
set -uo pipefail
cd "$(dirname "$0")/.."
source quality/images.env
source scripts/lib.sh
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
use_jdk25

mode=all; changed=0; names=()
for a in "$@"; do case "$a" in
  --fast|--built|--deps|--format|--test-rules) mode="${a#--}" ;;
  --changed) changed=1 ;;
  -h|--help) sed -n 2,14p "$0"; exit 0 ;;
  -*) echo "quality: unknown option $a" >&2; exit 2 ;;
  *) names+=("$a") ;;
esac; done

out=.factory/quality; mkdir -p "$out"
# SCAN_DNS=1.1.1.1 helps when the router doesn't find semgrep.dev, where the rules come from
dock() { docker run --rm ${SCAN_DNS:+--dns "$SCAN_DNS"} --user "$(id -u):$(id -g)" -e HOME=/tmp -e SEMGREP_SEND_METRICS=off -v "$PWD:/src:ro" -w /src "$@"; }

if [[ $mode == test-rules ]]; then
  dock "$SEMGREP_IMAGE" semgrep --test --metrics=off quality/semgrep; exit $?
fi

paths=()
if (( changed )); then
  mapfile -t paths < <(changed_modules)
  (( ${#paths[@]} )) || { echo "quality: no changed modules"; exit 0; }
else
  for n in "${names[@]}"; do p="$(resolve_module "$n")" || exit 2; paths+=("$p"); done
fi
targets=("${paths[@]}"); (( ${#targets[@]} )) || targets=(services platform infra)
targets+=(web e2e)

# Java files added since main. Older files keep their style, so diffs stay readable.
new_java() { { git diff --name-only --diff-filter=A "$(base_ref)" -- '*.java'; git ls-files --others --exclude-standard -- '*.java'; } | sort -u | grep -v '^quality/'; }
spotless_files() { new_java | sed 's/[.]/\\./g; s#^#.*/#' | paste -sd, -; }

if [[ $mode == format ]]; then
  files="$(spotless_files)"; [[ -n "$files" ]] || { echo "quality: no new Java files"; exit 0; }
  maven_lock; ./mvnw -B -ntp -q spotless:apply "-DspotlessFiles=$files"; exit $?
fi

step_semgrep() {
  dock "$SEMGREP_IMAGE" semgrep scan --metrics=off --json --quiet \
    --config quality/semgrep/healthpack.yml --config p/java --config p/typescript --config p/react --config p/owasp-top-ten --config p/secrets \
    --exclude-rule java.spring.security.audit.spring-actuator-non-health-enabled.spring-actuator-dangerous-endpoints-enabled \
    "${targets[@]}" pom.xml > "$out/semgrep.json" 2> "$out/semgrep.err" || return 2
  jq -e '(.paths.scanned|length) > 0' "$out/semgrep.json" >/dev/null || return 2
  jq -r '.results[] | "\(.extra.severity) \(.path):\(.start.line) \(.check_id|split(".")|last): \(.extra.message|split("\n")[0])"' "$out/semgrep.json"
  jq -e '.results|length == 0' "$out/semgrep.json" >/dev/null
}
step_gitleaks() {
  dock "$GITLEAKS_IMAGE" dir /src --no-banner --redact --exit-code 9 --config quality/gitleaks.toml -v 2> "$out/gitleaks.err"
  case $? in 0) ;; 9) return 1 ;; *) return 2 ;; esac
}
step_maven() {   # SpotBugs + FindSecBugs, and formatting of new files
  maven_lock
  local args=(-B -ntp -q -T1C) rc=0 files; files="$(spotless_files)"
  (( ${#paths[@]} )) && args+=(-pl "$(IFS=,; echo "${paths[*]}")" -am)
  ./mvnw "${args[@]}" test-compile spotbugs:spotbugs > "$out/maven.log" 2>&1 || { grep ERROR "$out/maven.log" | head -8; return 2; }
  python3 -I quality/spotbugs-report.py "${paths[@]}" || rc=$?
  if [[ -n "$files" ]] && ! ./mvnw -B -ntp -q spotless:check "-DspotlessFiles=$files" > "$out/format.log" 2>&1; then
    grep -qE "format violations" "$out/format.log" || { tail -5 "$out/format.log"; return 2; }
    echo "format: new files are not formatted; run scripts/quality.sh --format"; (( rc )) || rc=1
  fi
  return $rc
}
step_deps() {    # OSV reads a resolved SBOM: given bare pom.xml files it fails to resolve them and reports nothing
  maven_lock
  rm -f target/bom.json
  ./mvnw -B -ntp -q org.cyclonedx:cyclonedx-maven-plugin:2.9.3:makeAggregateBom -DoutputFormat=json -DincludeTestScope=false > "$out/sbom.log" 2>&1 || return 2
  cp target/bom.json "$out/bom.cdx.json"
  (( $(jq '.components|length' "$out/bom.cdx.json") > 50 )) || return 2
  dock "$OSV_IMAGE" scan source -L "/src/$out/bom.cdx.json" --format json > "$out/osv.json" 2> "$out/osv.err"
  (( $? <= 1 )) || return 2
  python3 -I quality/osv-report.py "$out/osv.json" quality/osv-baseline.json
}

steps=()
case $mode in
  fast) steps=(semgrep gitleaks) ;;
  deps) steps=(deps) ;;
  all|built)
        steps=(maven); [[ $mode == all ]] && steps=(semgrep gitleaks maven)
        # dependencies only change with a pom; a whole-repo run always checks them
        if (( ! ${#paths[@]} )) || [[ -n "$(git diff --name-only "$(base_ref)" -- '*pom.xml')" ]]; then steps+=(deps); fi ;;
esac

declare -A pid
for s in "${steps[@]}"; do ( "step_$s" > "$out/$s.txt" 2>>"$out/$s.err" ) & pid[$s]=$!; done
worst=0
for s in "${steps[@]}"; do
  wait "${pid[$s]}"; rc=$?
  case $rc in 0) state=clean ;; 1) state=FINDINGS ;; *) state="TOOL FAILED (see $out/$s.err)"; rc=2 ;; esac
  echo "quality: $s: $state"; head -40 "$out/$s.txt" | sed 's/^/  /'
  (( rc > worst )) && worst=$rc
done
exit $worst
