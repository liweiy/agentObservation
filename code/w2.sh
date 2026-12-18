#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
log=$(mktemp)
export OTEL_SERVICE_NAME=agent-app OTEL_METRICS_EXPORTER=none OTEL_LOGS_EXPORTER=none
export OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:14318 OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf
export OTEL_INSTRUMENTATION_JDBC_ENABLED=false OTEL_INSTRUMENTATION_JDBC_DATASOURCE_ENABLED=false
export SERVER_PORT=18988 APP_ENV=local
export BUILD_VERSION=$(git rev-parse --short HEAD 2>/dev/null || echo local)-$(shasum -a 256 code/agent-app/target/agent-app.jar | cut -c1-12)
unset SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD
java -javaagent:code/target/otel/opentelemetry-javaagent-2.15.0.jar -jar code/agent-app/target/agent-app.jar --spring.profiles.active=demo --server.address=127.0.0.1 >"$log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for i in $(seq 1 60); do
  kill -0 "$pid" || { tail "$log"; exit 1; }
  if grep -q 'Started AgentAppApplication' "$log"; then
    python3 code/w2.py
    exit 0
  fi
  sleep 1
done
exit 1
