#!/bin/sh
# Run after make verify && make otel-w1. No production endpoints or credentials.
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
pg=
collector=
cleanup() {
    if [ -n "$collector" ]; then docker stop "$collector" >/dev/null; fi
    if [ -n "$pg" ]; then docker stop "$pg" >/dev/null; fi
}
trap cleanup EXIT
export POSTGRES_PASSWORD=$(openssl rand -hex 24)
pg=$(docker run --rm -d -p 127.0.0.1::5432 -e POSTGRES_PASSWORD postgres:16-alpine)
port=$(docker port "$pg" 5432/tcp | cut -d: -f2)
export W1_TEST_DB="jdbc:postgresql://127.0.0.1:$port/postgres"
export SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD="$POSTGRES_PASSWORD"
for i in $(seq 1 40); do
  docker exec "$pg" pg_isready -h 127.0.0.1 -U postgres >/dev/null && break
  sleep 1
done
if [ "${WITH_COLLECTOR:-0}" = 1 ]; then
  image=otel/opentelemetry-collector-contrib:0.123.0
  config="$PWD/deploy/overlays/w1/collector-config.yaml"
  docker run --rm -v "$config:/config.yaml:ro" -e LF_BASE=http://localhost:3000 -e LF_AUTH=unused "$image" validate --config=/config.yaml
  sed '/^exporters:/,$d' "$config" > "$tmp/debug.yaml"
  cat >> "$tmp/debug.yaml" <<'YAML'
exporters:
  debug:
    verbosity: detailed
service:
  pipelines:
    traces:
      receivers: [otlp]
      processors: [memory_limiter, batch]
      exporters: [debug]
YAML
  chmod 644 "$tmp/debug.yaml"
  collector=$(docker run --rm -d -p 127.0.0.1::4318 -v "$tmp/debug.yaml:/config.yaml:ro" "$image" --config=/config.yaml)
  otlp=$(docker port "$collector" 4318/tcp | cut -d: -f2)
  export OTEL_EXPORTER_OTLP_ENDPOINT="http://127.0.0.1:$otlp" OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf
  export W1_EXPORTERS=logging,otlp
fi
sh code/smoke-w1.sh > "$tmp/result"
cat "$tmp/result"
trace=$(docker exec "$pg" psql -U postgres -Atc "SELECT trace_id FROM agent_message WHERE outcome='completed'")
test "${#trace}" = 32
grep -Fq "$trace" "$tmp/result"
if [ -n "$collector" ]; then
  docker logs "$collector" > "$tmp/collector.log" 2>&1
  grep -Fq "$trace" "$tmp/collector.log"
  echo "Collector received $trace"
fi
