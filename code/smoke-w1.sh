#!/bin/sh
set -eu
cd "$(dirname "$0")"
dir=$(mktemp -d)
export OTEL_TRACES_EXPORTER=${W1_EXPORTERS:-logging} OTEL_LOGS_EXPORTER=none OTEL_METRICS_EXPORTER=none
export OTEL_SERVICE_NAME=agent-app
export SERVER_PORT=${W1_PORT:-18987}
export SPRING_DATASOURCE_URL="${W1_TEST_DB:-jdbc:h2:file:$dir/demo}"
base="http://127.0.0.1:$SERVER_PORT"
start() {
  java -javaagent:target/otel/opentelemetry-javaagent-2.15.0.jar -jar agent-app/target/agent-app.jar --spring.profiles.active=demo --server.address=127.0.0.1 >"$dir/$1.log" 2>&1 &
  pid=$!
  trap 'kill "$pid" 2>/dev/null || true' EXIT
  for i in $(seq 1 60); do
    kill -0 "$pid" 2>/dev/null || { tail -25 "$dir/$1.log"; exit 1; }
    if grep -q 'Started AgentAppApplication' "$dir/$1.log" && curl -fsS "$base/actuator/health/readiness" >/dev/null; then return; fi
    sleep 1
  done
  exit 1
}
start first
result=$(curl -fsS "$base/chat" -H 'Content-Type: application/json' -d '{"text":"标准版退款期"}')
echo "$result"
id=$(echo "$result" | sed -n 's/.*"messageId":"\([^"]*\)".*/\1/p')
trace=$(echo "$result" | sed -n 's/.*"traceId":"\([0-9a-f]*\)".*/\1/p')
test "${#trace}" = 32
kill "$pid"
wait "$pid" || true
trap - EXIT
for span in agent.request retrieval.search llm.chat message.persist; do
  test "$(grep -F "$trace" "$dir/first.log" | grep -Fc "'$span'")" = 1
done
start second
curl -fsS "$base/v1/messages/$id" | grep -F "$trace"
echo "OK $dir"
