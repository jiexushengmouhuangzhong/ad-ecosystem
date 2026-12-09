#!/usr/bin/env bash
(
set -euo pipefail
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v db="$POSTGRES_DB" -v app_password="$APP_DB_PASSWORD" -v migrate_password="$MIGRATION_DB_PASSWORD" <<'SQL'
CREATE ROLE site_app LOGIN PASSWORD :'app_password';
CREATE ROLE site_migrate LOGIN PASSWORD :'migrate_password';
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO site_app, site_migrate;
ALTER SCHEMA public OWNER TO site_migrate;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO site_app;
ALTER DEFAULT PRIVILEGES FOR ROLE site_migrate IN SCHEMA public
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO site_app;
ALTER DEFAULT PRIVILEGES FOR ROLE site_migrate IN SCHEMA public
  GRANT USAGE, SELECT ON SEQUENCES TO site_app;
SQL
)
