#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
if [ ! -e .env ]; then
  (
    set -C
    for key in DB_PASS CH_PASS REDIS_PASS S3_PASS SALT NEXT ENC LOGIN; do
      echo "$key=$(openssl rand -hex 32)"
    done
    pk=pk-lf-$(openssl rand -hex 16)
    sk=sk-lf-$(openssl rand -hex 16)
    echo "PK=$pk"
    echo "SK=$sk"
    echo "LF_AUTH='Basic $(printf '%s:%s' "$pk" "$sk" | openssl base64 -A)'"
  ) > .env
fi
docker compose config -q
docker compose up -d --wait --wait-timeout 360
