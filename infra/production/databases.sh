#!/usr/bin/env bash
# Runs once, when PostgreSQL starts with an empty volume: a database for each service, and a login that owns it and
# can't open any other. SERVICE_PASSWORDS holds "name=password" pairs.
set -euo pipefail

for pair in $SERVICE_PASSWORDS; do
  name="${pair%%=*}"
  # The password goes in as a variable, which psql quotes
  psql -v ON_ERROR_STOP=1 -q -U postgres -v name="$name" -v password="${pair#*=}" <<'SQL'
CREATE ROLE :"name" LOGIN PASSWORD :'password';
CREATE DATABASE :"name" OWNER :"name";
REVOKE ALL ON DATABASE :"name" FROM PUBLIC;
SQL
done

# Only a superuser may add this one. ai-service's migration then finds it there
psql -v ON_ERROR_STOP=1 -q -U postgres -d ai -c 'CREATE EXTENSION vector'
