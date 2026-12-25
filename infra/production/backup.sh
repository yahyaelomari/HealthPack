#!/usr/bin/env bash
# Backups of every database, Keycloak's logins included. Called by scripts/production.sh, which sets COMPOSE.
#
#   backup.sh take <settings folder>              one encrypted file in <settings folder>/backups, and a copy in the storage
#   backup.sh check <file> <private key>          restores it into a throwaway PostgreSQL and looks inside
#   backup.sh restore <file> <private key>        replaces the databases of the server with it
#
# It copies the whole PostgreSQL server at one moment. A dump of each database would be simpler to read, but the dumps
# would be seconds apart, and one could then hold a visit whose patient is missing in the other.
set -euo pipefail
POSTGRES_IMAGE=pgvector/pgvector:pg17-bookworm
compose() { docker compose "${COMPOSE[@]}" "$@"; }
read -ra COMPOSE <<< "${COMPOSE_ARGUMENTS:-}"
fail() { echo "backup: $1" >&2; exit 1; }

# The key on the server can only encrypt. Reading a backup takes the private one, which is kept elsewhere
with_keyring() { # command...   gpg wants a folder for its keys: a new one each time, never the user's own
  local result=0
  GNUPGHOME=$(mktemp -d); export GNUPGHOME
  "$@" || result=$?
  gpgconf --kill all; rm -rf "$GNUPGHOME"
  return $result
}
encrypt() { gpg --batch --quiet --trust-model always --compress-algo none --recipient-file "$1" --encrypt; }
decrypt() { gpg --batch --quiet --import "$2" && gpg --batch --quiet --decrypt "$1"; }

# Unpacks a backup into a volume and compares every file with the checksums that PostgreSQL wrote into it
unpack() { # file, private key, volume
  with_keyring decrypt "$1" "$2" | docker run --rm -i --network none -v "$3:/restored" --entrypoint bash "$POSTGRES_IMAGE" -c '
    set -euo pipefail
    [[ -z "$(ls -A /restored)" ]] || { echo "the volume is not empty" >&2; exit 1; }
    tar -xz -C /restored; chown -R postgres:postgres /restored; chmod 700 /restored
    gosu postgres pg_verifybackup --quiet /restored'
}

keys() { # folder
  gpg --batch --quiet --passphrase '' --quick-generate-key 'HealthPack backups' default default never 2> /dev/null
  gpg --batch --armor --export > "$1/backup-public.asc"
  gpg --batch --armor --export-secret-keys > "$1/backup-private.asc"
}

take() { # settings folder
  local to="$1/backups" file
  file="healthpack-$(date -u +%Y-%m-%dT%H%M%SZ).backup"
  umask 077; mkdir -p "$to"
  # shellcheck disable=SC2064
  trap "rm -f '$to/$file.part'" EXIT   # half a backup must never look like one
  compose exec -T postgres pg_basebackup -U postgres -D - -Ft -X fetch --checkpoint=fast | gzip |
    with_keyring encrypt "$1/backup-public.asc" > "$to/$file.part"
  mv "$to/$file.part" "$to/$file"
  send "$1/settings" "$to/$file"
  # A week stays here for a quick restore. How long the storage keeps its copies is a rule of the storage
  find "$to" -name 'healthpack-*.backup' -mtime +7 -delete
  echo "$to/$file ($(du -h "$to/$file" | cut -f1))"
}

send() { # settings, file
  local bucket endpoint region key secret
  value() { sed -n "s/^$1=//p" "$2" | tail -1; }
  bucket=$(value BACKUP_BUCKET "$1")
  [[ -n "$bucket" ]] || { echo "backup: BACKUP_BUCKET is empty, so this backup is only on this server" >&2; return; }
  endpoint=$(value BACKUP_ENDPOINT "$1"); region=$(value BACKUP_REGION "$1")
  key=$(value BACKUP_ACCESS_KEY "$1"); secret=$(value BACKUP_SECRET_KEY "$1")
  # The login goes in through stdin: every user of the server can read the arguments of a command
  curl -sS --fail --retry 3 --config - --aws-sigv4 "aws:amz:${region:-us-east-1}:s3" -T "$2" \
    "$endpoint/$bucket/$(basename "$2")" <<< "user = \"$key:$secret\"" || fail "the copy did not reach the storage. It is in $2"
}

check() { # file, private key
  local name="healthpack-check-$$" databases database
  # shellcheck disable=SC2064
  trap "docker rm -f $name > /dev/null 2>&1; docker volume rm $name > /dev/null 2>&1" EXIT
  docker volume create "$name" > /dev/null
  unpack "$1" "$2" "$name"
  docker run -d --name "$name" --network none -v "$name:/var/lib/postgresql/data" "$POSTGRES_IMAGE" > /dev/null
  for _ in $(seq 60); do docker exec "$name" pg_isready -q -h 127.0.0.1 -U postgres && break; sleep 1; done
  ask() { docker exec "$name" psql -U postgres -d "$1" -v ON_ERROR_STOP=1 -Atc "$2"; }
  databases=$(ask postgres "select datname from pg_database where not datistemplate and datname <> 'postgres' order by 1")
  [[ -n "$databases" ]] || fail "there is no database in it"
  for database in $databases; do
    # Reads every row of every table, which a file that merely starts would not prove
    docker exec "$name" pg_dump -U postgres "$database" > /dev/null || fail "$database can't be read"
    # shellcheck disable=SC2016
    echo "  $database: $(ask "$database" "select count(*) || ' tables, ' || coalesce(sum((xpath('/row/n/text()', query_to_xml(format('select count(*) as n from %I.%I', schemaname, tablename), false, true, '')))[1]::text::bigint), 0) || ' rows' from pg_tables where schemaname = 'public'")"
  done
}

restore() { # file, private key
  local volume running safe
  running=$(compose ps --services --status running)
  volume=$(compose config --format json | jq -r '.volumes["postgres-data"].name')
  echo "This stops HealthPack and replaces all its databases with $(basename "$1"). Everything written since then is gone."
  read -rp "Type REPLACE to go on: " answer; [[ "$answer" == REPLACE ]] || fail "nothing was changed"
  # Unpacked and checked first, so a broken backup costs nothing
  docker volume create "$volume-restored" > /dev/null   # unpack refuses it if an earlier try left something there
  unpack "$1" "$2" "$volume-restored" || { docker volume rm "$volume-restored" > /dev/null; fail "this backup can't be used. Nothing was changed"; }
  compose stop
  copy() { docker run --rm --network none -v "$1:/from:ro" -v "$2:/to" --entrypoint sh "$POSTGRES_IMAGE" -c 'find /to -mindepth 1 -delete && cp -a /from/. /to/'; }
  # With the time in its name: after a second restore, the first one still has what was there in the beginning
  safe="$volume-before-$(date -u +%Y-%m-%dT%H%M%SZ)"
  docker volume create "$safe" > /dev/null
  copy "$volume" "$safe"
  copy "$volume-restored" "$volume"
  docker volume rm "$volume-restored" > /dev/null
  # The audit log went back in time as well, but not its place in Kafka, which still has the facts of the lost hours.
  # So audit-service reads all of them again. It skips what it has
  if grep -q '^audit-service$' <<< "$running"; then
    compose up -d --wait kafka
    compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 \
      --group audit-service --reset-offsets --to-earliest --all-topics --execute > /dev/null ||
      echo "backup: the audit log will not know what happened after this backup, because its place in Kafka could not be changed" >&2
  fi
  # shellcheck disable=SC2086
  [[ -z "$running" ]] || compose up -d --wait --wait-timeout 600 $running
  echo "Restored. What was there before is in the volume $safe: remove it when you no longer need it"
}

case "${1:-}" in
  keys) with_keyring keys "$2" ;;   # for scripts/production.sh settings
  take) take "$2" ;;
  check) check "$2" "$3" ;;
  restore) restore "$2" "$3" ;;
  *) sed -n 2,6p "$0"; exit 2 ;;
esac
