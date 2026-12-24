#!/usr/bin/env bash
# Local SonarQube (http://localhost:9100). Credentials live outside the repo, in ~/.config/healthpack/sonar.env.
#   scripts/sonar.sh up       start it; the first time, replaces the default password and creates a token
#   scripts/sonar.sh scan     compile and analyse the repo (coverage comes from the last scripts/check.sh)
#   scripts/sonar.sh gate     print the quality gate and open issue counts
#   scripts/sonar.sh mcp      the MCP server Claude Code starts (see .mcp.json)
#   scripts/sonar.sh down     stop it; data is kept
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib.sh; source scripts/stamp.sh; source quality/images.env
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
url=http://localhost:9100; key=healthpack; cred="$HOME/.config/healthpack/sonar.env"
compose() { docker compose -f quality/sonar-compose.yml "$@"; }
load() { [[ -r "$cred" ]] || { echo "sonar: no credentials; run scripts/sonar.sh up" >&2; exit 1; }; source "$cred"; }
# Credentials go to curl on stdin, never in the process list.
api() { curl -sS --fail-with-body -K <(printf 'user = "%s:"\n' "$SONAR_TOKEN") "$@"; }

case "${1:-}" in
  up)
    compose up -d
    for _ in $(seq 60); do curl -s "$url/api/system/status" | grep -q '"UP"' && break; sleep 3; done
    curl -s "$url/api/system/status" | grep -q '"UP"' || { echo "sonar: not up after 3 minutes" >&2; exit 1; }
    if [[ ! -f "$cred" ]]; then
      pw="Hp1!$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
      mkdir -p "$(dirname "$cred")"; umask 077
      printf 'SONAR_ADMIN_PASSWORD=%q\n' "$pw" > "$cred"
      curl -sS --fail-with-body -u admin:admin -X POST "$url/api/users/change_password" \
        --data-urlencode login=admin --data-urlencode previousPassword=admin --data-urlencode password@<(printf %s "$pw")
      token=$(curl -sS --fail-with-body -K <(printf 'user = "admin:%s"\n' "$pw") -X POST "$url/api/user_tokens/generate" \
        -d name=healthpack-factory -d type=USER_TOKEN | jq -r .token)
      printf 'SONAR_TOKEN=%q\n' "$token" >> "$cred"
      echo "sonar: login is admin; the password is in $cred"
    fi
    echo "sonar: up at $url" ;;
  scan)
    load; use_jdk25; maven_lock
    stamp_begin $(all_modules)
    ./mvnw -B -ntp -q -T1C test-compile
    rm -f target/sonar/report-task.txt
    SONAR_TOKEN="$SONAR_TOKEN" ./mvnw -B -ntp -q sonar:sonar -Dsonar.host.url="$url" -Dsonar.projectKey="$key" -Dsonar.projectName=HealthPack
    # Wait for the server to process this analysis; otherwise the gate below would be the previous one.
    task=$(sed -n 's/^ceTaskId=//p' target/sonar/report-task.txt); state=PENDING
    for _ in $(seq 60); do
      state=$(api "$url/api/ce/task?id=$task" | jq -r .task.status)
      [[ "$state" == PENDING || "$state" == IN_PROGRESS ]] || break; sleep 2
    done
    [[ "$state" == SUCCESS ]] || { echo "sonar: analysis $state" >&2; exit 2; }
    "$0" gate
    stamp_pass sonar ;;   # only reached when the gate is OK; the commit hook looks for it
  gate)
    load
    status=$(api "$url/api/qualitygates/project_status?projectKey=$key" | jq -r .projectStatus.status)
    echo "sonar: quality gate $status"
    api "$url/api/issues/search?componentKeys=$key&resolved=false&ps=1&facets=impactSeverities,impactSoftwareQualities" |
      jq -r '"issues: \(.total)", (.facets[]|"\(.property): " + ([.values[]|"\(.val)=\(.count)"]|join(" ")))'
    [[ "$status" == OK ]] && exit 0
    # Say what failed and where, so nobody has to guess
    api "$url/api/qualitygates/project_status?projectKey=$key" |
      jq -r '.projectStatus.conditions[]|select(.status=="ERROR")|"failed: \(.metricKey) is \(.actualValue), limit \(.errorThreshold)"'
    api "$url/api/issues/search?componentKeys=$key&resolved=false&ps=20" |
      jq -r '.issues[]|"  \(.component|sub("^[^:]*:";"")):\(.line // 0) \(.rule): \(.message)"'
    api "$url/api/measures/component_tree?component=$key&qualifiers=FIL&ps=500&metricKeys=new_uncovered_lines,new_lines_to_cover,new_uncovered_conditions,new_duplicated_lines,new_violations" |
      jq -r '.components[]|.path as $p|[.measures[]|select((.period.value|tonumber)>0)|"\(.metric)=\(.period.value)"]|select(any(test("uncovered|duplicated|violations")))|"  \($p): "+join(" ")'
    exit 1 ;;
  mcp)
    load
    export SONARQUBE_TOKEN="$SONAR_TOKEN" SONARQUBE_URL="$url"
    exec docker run -i --rm --init --network host -e SONARQUBE_TOKEN -e SONARQUBE_URL -e SONARQUBE_READ_ONLY=true -e TELEMETRY_DISABLED=true "$SONAR_MCP_IMAGE" ;;
  down) compose stop ;;
  *) sed -n 2,8p "$0"; exit 1 ;;
esac
