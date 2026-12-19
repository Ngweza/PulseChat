#!/bin/sh
set -eu
cd "$(dirname "$0")"
command -v docker >/dev/null
docker info >/dev/null
docker compose version >/dev/null
command -v openssl >/dev/null
command -v curl >/dev/null
if ! docker image inspect pulsechat-spilo:17.12 >/dev/null 2>&1; then
  echo "Imagem Spilo em falta. Importe primeiro o arquivo Docker fornecido."
  exit 1
fi
echo "A preparar credenciais, certificados SSL e rede HA..."
sh ./preflight.sh
sh ./setup.sh
echo "A iniciar a infraestrutura HA..."
docker compose -p pulsechat-ha-test -f docker-compose.yml -f postgres-compose.yml -f postgres-ssl.yml -f haproxy-compose.yml config --quiet
docker compose -p pulsechat-ha-test -f docker-compose.yml -f postgres-compose.yml -f postgres-ssl.yml -f haproxy-compose.yml up -d
echo "A aguardar pelo servidor PostgreSQL principal..."
attempt=0
until docker exec pulsechat-ha-test-pg17a sh -c 'PGCONNECT_TIMEOUT=5 PGSSLMODE=require PGPASSWORD="$PGPASSWORD_SUPERUSER" psql -h pulsechat-ha-test-haproxy -U postgres -d postgres -Atc "SELECT NOT pg_is_in_recovery()"' 2>/dev/null | grep -qx t; do
  attempt=$((attempt + 1))
  [ "$attempt" -lt 60 ] || { echo "Timeout PostgreSQL"; exit 1; }
  sleep 5
done
echo "PostgreSQL principal disponivel."
echo "A inicializar a base de dados PulseChat..."
sh ./init-db.sh
echo "A iniciar a aplicacao PulseChat..."
cd ..
docker compose -p pulsechat-final-ha -f docker-compose.ha.yml config --quiet
docker compose -p pulsechat-final-ha -f docker-compose.ha.yml up -d --build
echo "A verificar a disponibilidade da aplicacao..."
attempt=0
until curl -fsS --max-time 5 "http://localhost:${PULSECHAT_HTTP_PORT:-8080}/health" >/dev/null 2>&1; do
  attempt=$((attempt + 1))
  [ "$attempt" -lt 60 ] || { echo "Timeout PulseChat"; exit 1; }
  sleep 5
done
echo "PulseChat disponivel."
