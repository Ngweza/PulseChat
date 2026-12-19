#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
if [ "$(uname -s)" = Darwin ] && command -v brew >/dev/null 2>&1; then
  export PATH="$(brew --prefix openssl@3)/bin:$PATH"
fi
if [ ! -e .env ]; then
  printf "PGUSER_SUPERUSER=postgres\nPGPASSWORD_SUPERUSER=%s\nPGUSER_STANDBY=standby\nPGPASSWORD_STANDBY=%s\n" "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > .env
fi
if [ ! -e ../.env ]; then
  printf "PORT=3000\nCLIENT_ORIGIN=*\nJWT_SECRET=%s\nPOSTGRES_PASSWORD=%s\nREPLICATION_PASSWORD=%s\nPULSEBOT_INTERNAL_SECRET=%s\n" "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > ../.env
fi
mkdir -p certs
chmod 700 certs
if [ ! -e certs/ca.key ] && [ ! -e certs/ca.crt ]; then
  openssl genrsa -out certs/ca.key 4096
  openssl req -x509 -new -key certs/ca.key -sha256 -days 3650 -out certs/ca.crt -subj "/CN=PulseChat HA Root CA" -addext "basicConstraints=critical,CA:TRUE" -addext "keyUsage=critical,keyCertSign,cRLSign"
fi
test -s certs/ca.key && test -s certs/ca.crt || exit 1
for node in pg17a pg17b; do
  if [ ! -e "certs/$node.key" ] && [ ! -e "certs/$node.crt" ]; then
    openssl genrsa -out "certs/$node.key" 2048
  fi
  test -s "certs/$node.key" || exit 1
done
for node in pg17a pg17b; do
  if [ ! -e "certs/$node.crt" ]; then
    openssl req -new -key "certs/$node.key" -out "certs/$node.csr" -subj "/CN=pulsechat-ha-test-haproxy"
  fi
done
for node in pg17a pg17b; do
  if [ ! -e "certs/$node.crt" ]; then
    printf "basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:pulsechat-ha-test-haproxy,DNS:%s\n" "$node" > "certs/$node.ext"
  fi
done
for node in pg17a pg17b; do
  if [ ! -e "certs/$node.crt" ]; then
    openssl x509 -req -in "certs/$node.csr" -CA certs/ca.crt -CAkey certs/ca.key -CAcreateserial -out "certs/$node.crt" -days 365 -sha256 -extfile "certs/$node.ext"
  fi
done
for node in pg17a pg17b; do
  openssl verify -CAfile certs/ca.crt -purpose sslserver -verify_hostname pulsechat-ha-test-haproxy "certs/$node.crt"
  openssl verify -CAfile certs/ca.crt -verify_hostname "$node" "certs/$node.crt"
done
docker network inspect pulsechat-ha-test-net >/dev/null 2>&1 || docker network create pulsechat-ha-test-net
