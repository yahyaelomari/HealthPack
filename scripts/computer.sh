#!/usr/bin/env bash
# HealthPack on this computer, for visitors from the internet: the demo of docs/free-server.md, behind Tailscale instead
# of on a server. docs/own-computer.md explains it.
#
#   scripts/computer.sh start     starts everything with fresh invented patients, and opens it to the internet
#   scripts/computer.sh stop      closes it and stops everything
#   scripts/computer.sh status    says whether visitors can reach it
#   scripts/computer.sh remove    stops it and deletes its data and passwords
#
# Nothing starts by itself with the computer. start uses the newest published images; IMAGES=healthpack VERSION=local
# in front of it uses those of scripts/images.sh.
set -euo pipefail
cd "$(dirname "$0")/../infra/production"
export DOCKER_HOST="${DOCKER_HOST:-unix:///var/run/docker.sock}"
here=generated/computer
declare -A PORTS=([443]=18600 [8443]=18601 [10000]=18602)   # what Tailscale opens, and where computer.compose.yaml listens
ARGUMENTS="-p healthpack-computer -f compose.yaml -f demo.compose.yaml -f computer.compose.yaml --env-file $here/settings"
# shellcheck disable=SC2086   # these are several arguments
compose() { docker compose $ARGUMENTS "$@"; }
fail() { echo "computer: $1" >&2; exit 1; }
say() { echo "$(date +%H:%M:%S)  $1"; }

settings() { # everything that a server has too, then what differs here
  ../../scripts/production.sh settings-to "$here" "$1" "nobody@$1"
  cat >> "$here/settings" <<END
LOGIN_URL=https://$1:8443
S3_ENDPOINT=http://storage:9000
S3_PUBLIC_ENDPOINT=https://$1:10000
S3_ACCESS_KEY=healthpack
S3_SECRET_KEY=$(openssl rand -hex 24)
REALM=./$here/realm
SIGNING=./$here/signing
KEYCLOAK_ADMIN_PORT=18603
MAILBOX_PORT=18604
CLINIC_TIME_ZONE=Europe/Paris
RESTART=no
DEMO=true
END
}

# While these three programs run, the computer is open. They end with it, so a restart never opens it again
unit() { echo "healthpack-visitors-$1"; }
is_open() { grep -qF "$1:$2" <<< "$(tailscale funnel status --json 2> /dev/null)"; }
open_door() { # domain. One after the other: Tailscale refuses two changes at the same moment
  local port link began asked=""; began=$(date +%s)
  for port in "${!PORTS[@]}"; do
    systemctl --user reset-failed "$(unit "$port")" 2> /dev/null || true
    systemd-run --user --quiet --collect --unit "$(unit "$port")" tailscale funnel --yes --https="$port" "http://127.0.0.1:${PORTS[$port]}"
    for _ in $(seq 300); do
      if is_open "$1" "$port"; then continue 2; fi
      systemctl --user is-active --quiet "$(unit "$port")" || break
      # Tailscale asks the owner of the account once whether a computer may be open to the internet
      link=$(journalctl --user -u "$(unit "$port")" --since "@$began" -o cat 2> /dev/null | grep -oE 'https://login\.tailscale\.com/f/funnel\S*' | tail -1 || true)
      if [[ -n "$link" && -z "$asked" ]]; then say "Tailscale needs your permission first, once: $link"; asked=1; fi
      sleep 1
    done
    journalctl --user -u "$(unit "$port")" -n 5 --no-pager -o cat >&2
    fail "Tailscale didn't open port $port"
  done
}
close_door() { local port; for port in "${!PORTS[@]}"; do systemctl --user stop "$(unit "$port")" 2> /dev/null || true; done; }

# Asks like a stranger: another name server, because this computer knows its own name by a private address
code() { curl -s -m 10 -o /dev/null -w '%{http_code}' --doh-url https://1.1.1.1/dns-query "$1" || true; }
reachable() {
  [[ "$(code "https://$1/health")" == 200 && "$(code "https://$1:8443/realms/healthpack/.well-known/openid-configuration")" == 200 ]]
}

name() {
  local status; status=$(tailscale status --json 2> /dev/null) || fail "Tailscale isn't running. Try: sudo tailscale up"
  [[ "$(jq -r .BackendState <<< "$status")" == Running ]] || fail "Tailscale isn't connected. Try: sudo tailscale up"
  jq -r '.Self.DNSName | rtrimstr(".")' <<< "$status"
}

start() {
  local domain; domain=$(name)
  umask 077; mkdir -p "$here/certificate"
  # Also shows whether this user may tell Tailscale what to do
  tailscale cert --cert-file "$here/certificate/certificate.pem" --key-file "$here/certificate/key.pem" "$domain" > "$here/tailscale.log" 2>&1 ||
    { cat "$here/tailscale.log" >&2; fail "no certificate for $domain. Once: sudo tailscale set --operator=$USER, and turn on HTTPS Certificates at login.tailscale.com/admin/dns"; }
  if [[ -s "$here/settings" ]]; then
    [[ "$(sed -n 's/^DOMAIN=//p' "$here/settings")" == "$domain" ]] || fail "this computer has another name now, $domain. Run remove, then start"
  else
    settings "$domain"
  fi
  chmod 755 "$here" "$here/certificate"
  (( $(awk '/MemAvailable/ {print int($2/1048576)}' /proc/meminfo) >= 9 )) || [[ -n "$(compose ps -q)" ]] ||
    fail "HealthPack needs 9 GB of free memory. Close something big first"

  close_door   # nobody comes in while the patients are being replaced
  if [[ "${VERSION:-latest}" != local ]]; then
    say "looking for newer images. The first time, this takes some minutes"
    # Twice, because a name server that is slow once mostly answers the second time
    compose --progress quiet pull 2> "$here/pull.log" || compose --progress quiet pull 2> "$here/pull.log" ||
      say "couldn't get all of them, so those from last time have to do"
  fi
  say "starting. This takes a few minutes"
  # Later starts need the services only once: demo.sh starts them, with empty databases
  if [[ -e "$here/loaded" ]]; then
    compose up -d --wait --wait-timeout 300 postgres redis kafka rabbitmq keycloak storage mail
  else
    compose up -d --wait --wait-timeout 600
  fi > "$here/start.log" 2>&1 || { tail -15 "$here/start.log" >&2; fail "it didn't start. More in infra/production/$here/start.log"; }
  say "loading the invented patients"
  { COMPOSE_ARGUMENTS="$ARGUMENTS" ./demo.sh && compose up -d --wait --wait-timeout 600; } >> "$here/start.log" 2>&1 ||
    { tail -15 "$here/start.log" >&2; fail "the patients couldn't be loaded. More in infra/production/$here/start.log"; }
  touch "$here/loaded"

  say "opening it to the internet"; open_door "$domain"
  for _ in $(seq 120); do
    if reachable "$domain"; then
      say "ready: https://$domain"
      echo "Logins: pat.jones (a patient), dr.doe (a doctor), sam.lee (a pharmacist). Password: healthpack-demo"
      return
    fi
    sleep 5
  done
  systemctl --user status "$(unit 443)" --no-pager -n 8 >&2 || true
  fail "it runs, but can't be reached from the internet. A new name can take ten minutes: try status again later"
}

stop() {
  close_door; say "closed to the internet"
  [[ ! -s "$here/settings" ]] || compose down --remove-orphans -t 45 > "$here/stop.log" 2>&1 || { tail -5 "$here/stop.log" >&2; fail "it didn't stop"; }
  say "stopped"
}

mkdir -p generated; chmod 700 generated
exec 9< ../../scripts/computer.sh
case "${1:-}" in
  start) flock -n 9 || fail "it is starting or stopping already"; start 9<&- ;;
  stop) flock -n 9 || fail "it is starting or stopping already"; stop ;;
  status)
    domain=$(name)
    # Name servers don't all know a new address yet, so one miss says little
    if reachable "$domain" || { sleep 2; reachable "$domain"; } || { sleep 2; reachable "$domain"; }; then echo "online: https://$domain"; else echo "offline"; exit 1; fi ;;
  remove)
    flock -n 9 || fail "it is starting or stopping already"
    close_door
    [[ ! -s "$here/settings" ]] || compose down -v --remove-orphans > /dev/null 2>&1
    rm -rf "$here"; echo "removed" ;;
  *) sed -n 2,13p ../../scripts/computer.sh; exit 2 ;;
esac
