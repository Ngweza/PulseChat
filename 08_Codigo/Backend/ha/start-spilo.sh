#!/bin/sh
set -e
mkdir -p /run/postgresql /run/certs
chown postgres:postgres /run/postgresql /run/certs
install -m 644 /tls/server.crt /run/certs/server.crt
install -o postgres -g postgres -m 600 /tls/server.key /run/certs/server.key
exec /bin/sh /launch.sh init
