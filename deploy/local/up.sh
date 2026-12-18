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
# 路径相对第一份 Compose 文件。双后端模式覆盖 Collector 的配置挂载。
case "${1:-single}" in
  dual) set -- -f compose.yaml -f ../overlays/next/local.yaml ;;
  single) set -- -f compose.yaml ;;
  *) echo "Usage: sh deploy/local/up.sh [single|dual]" >&2; exit 2 ;;
esac
docker compose "$@" config -q
docker compose "$@" up -d --wait --wait-timeout 360
