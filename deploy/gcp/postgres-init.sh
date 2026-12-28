#!/bin/sh
# Runs once, when the Postgres volume is first created. Same roles as docker/postgres/create-factoryhub-db.sql,
# with the password from .env: factoryhub (login, owns the schema, runs migrations) and factoryhub_app (NOLOGIN,
# the role the API switches to so row-level security applies, D-63).
set -eu
psql -v ON_ERROR_STOP=1 --username postgres --set pw="$FACTORYHUB_DB_PASSWORD" <<'SQL'
CREATE ROLE factoryhub LOGIN PASSWORD :'pw';
CREATE DATABASE factoryhub OWNER factoryhub;
REVOKE ALL ON DATABASE factoryhub FROM PUBLIC;
CREATE ROLE factoryhub_app NOLOGIN;
GRANT factoryhub_app TO factoryhub;
SQL
