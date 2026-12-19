#!/bin/sh
set -eu
if { docker ps -a --format "{{.Names}}"; docker volume ls --format "{{.Name}}"; docker network ls --format "{{.Name}}"; } | grep -Eq "^pulsechat-(ha-test|final-ha)([-_]|$)"; then
  echo "Instalacao bloqueada: existem recursos Docker PulseChat HA."
  exit 1
fi
command -v lsof >/dev/null || { echo "Instale lsof antes de continuar."; exit 1; }
for port in 13001 13002 15437 15438 15439 16379 "${PULSECHAT_HTTP_PORT:-8080}"; do
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    echo "Instalacao bloqueada: porta $port ocupada."
    exit 1
  fi
done
