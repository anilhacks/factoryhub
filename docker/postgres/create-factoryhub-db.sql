-- Creates the factoryHub role and databases inside the shared local Postgres 16
-- container (alpineslate-postgres-1). Safe to re-run: existing objects are kept.
-- Run with: docker exec -i alpineslate-postgres-1 psql -U postgres < docker/postgres/create-factoryhub-db.sql
-- Local development only; the password below must never be used outside a developer machine.

SELECT 'CREATE ROLE factoryhub LOGIN PASSWORD ''factoryhub'''
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'factoryhub')\gexec

SELECT 'CREATE DATABASE factoryhub OWNER factoryhub'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'factoryhub')\gexec

SELECT 'CREATE DATABASE factoryhub_test OWNER factoryhub'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'factoryhub_test')\gexec

REVOKE ALL ON DATABASE factoryhub FROM PUBLIC;
REVOKE ALL ON DATABASE factoryhub_test FROM PUBLIC;
