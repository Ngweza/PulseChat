#!/bin/sh
set -eu
cd "$(dirname "$0")"
test -s ../.env
test -s .env
test -s certs/ca.crt
test -s ../database/init/01-schema.sql
test -s ../database/init/02-pulsebot.sql
docker exec -i pulsechat-ha-test-pg17a sh -c "cat > /tmp/pulsechat-ca.crt" < certs/ca.crt
db_psql() {
  docker exec -i pulsechat-ha-test-pg17a sh -c 'PGCONNECT_TIMEOUT=5 PGSSLMODE=verify-full PGSSLROOTCERT=/tmp/pulsechat-ca.crt PGPASSWORD="$PGPASSWORD_SUPERUSER" psql -X -h pulsechat-ha-test-haproxy -U postgres -v ON_ERROR_STOP=1 "$@"' sh "$@"
}
APP_PASSWORD=$(sed -n "s/^POSTGRES_PASSWORD=//p" ../.env)
test -n "$APP_PASSWORD" || { echo "POSTGRES_PASSWORD em falta"; exit 1; }
case "$APP_PASSWORD" in *[!0-9a-f]*) echo "Password deve ser hexadecimal"; exit 1;; esac
printf "SELECT format('CREATE ROLE chatuser LOGIN PASSWORD %%L', '%s') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'chatuser');\n\\gexec\n" "$APP_PASSWORD" | db_psql -d postgres
printf "%s\n" "SELECT 'CREATE DATABASE chatdb OWNER chatuser' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'chatdb');" "\gexec" | db_psql -d postgres
TABLE_COUNT=$(db_psql -d chatdb -Atc "SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")
echo "Tabelas existentes: $TABLE_COUNT"
if [ "$TABLE_COUNT" -eq 0 ]; then
  echo "A inicializar a base de dados..."
  cat ../database/init/01-schema.sql ../database/init/02-pulsebot.sql | db_psql -d chatdb -1 -c "SET ROLE chatuser;" -f -
fi
TABLE_COUNT=$(db_psql -d chatdb -Atc "SELECT count(*) FROM pg_tables WHERE schemaname = 'public'")
[ "$TABLE_COUNT" -eq 10 ] || { echo "Estrutura inesperada da base de dados"; exit 1; }
echo "Estrutura PostgreSQL: 10 tabelas presentes."
VIEW_COUNT=$(db_psql -d chatdb -Atc "SELECT count(*) FROM pg_views WHERE schemaname = 'public'")
[ "$VIEW_COUNT" -eq 4 ] || { echo "Quantidade inesperada de vistas"; exit 1; }
echo "Estrutura PostgreSQL: 4 vistas presentes."
BOT_COUNT=$(db_psql -d chatdb -Atc "SELECT count(*) FROM public.users WHERE username = 'PulseBot' AND id = '942fc0a4-daac-487b-a818-9b3574586eb3'")
[ "$BOT_COUNT" -eq 1 ] || { echo "Utilizador PulseBot em falta"; exit 1; }
echo "Utilizador PulseBot validado."
printf "%s\n" "$APP_PASSWORD" | docker exec -i pulsechat-ha-test-pg17a sh -c 'read -r PGPASSWORD; export PGPASSWORD; PGCONNECT_TIMEOUT=5 PGSSLMODE=verify-full PGSSLROOTCERT=/tmp/pulsechat-ca.crt psql -X -h pulsechat-ha-test-haproxy -U chatuser -d chatdb -v ON_ERROR_STOP=1 -c "SELECT current_user;"'
echo "Credenciais da aplicacao validadas."
