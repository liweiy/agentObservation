#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
umask 077
tmp=$(mktemp -d)
echo "logs: $tmp"
pids=""
db=""
# 只清理本次脚本创建的进程与临时数据库，保留共享的观测后端。
cleanup() {
  for pid in $pids; do kill "$pid" 2>/dev/null || true; done
  if [ -n "$db" ]; then docker stop "$db" >/dev/null; fi
}
trap cleanup EXIT
token(){ openssl rand -hex 24; }
dbpass=$(token)
db=$(POSTGRES_PASSWORD="$dbpass" docker run -d --rm -p 127.0.0.1::5432 -e POSTGRES_PASSWORD postgres:16-alpine)
port=$(docker port "$db" 5432/tcp | cut -d: -f2)
url="jdbc:postgresql://127.0.0.1:$port/postgres"
key=$(token)
user1=$(token)
user2=$(token)
operator=$(token)
approver=$(token)
export JAVA_TOOL_OPTIONS="-Xmx256m -XX:ActiveProcessorCount=2"
export OTEL_TRACES_EXPORTER=otlp OTEL_LOGS_EXPORTER=none OTEL_METRICS_EXPORTER=none
export OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:14318
export OTEL_INSTRUMENTATION_JDBC_ENABLED=false OTEL_INSTRUMENTATION_JDBC_DATASOURCE_ENABLED=false
export BUILD_VERSION=$(shasum -a 256 code/agent-app/target/agent-app.jar | cut -c1-16)
agent=-javaagent:code/target/otel/opentelemetry-javaagent-2.15.0.jar
unset LF_AUTH LF_BASE MODEL_API_KEY SESSION_TOKENS SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD
MARKETING_TOKEN="$key" OPERATOR_TOKEN="$operator" APPROVER_TOKEN="$approver" OTEL_SERVICE_NAME=marketing-service \
java "$agent" -jar code/marketing-service/target/marketing-service.jar --spring.profiles.active=sandbox --server.port=19083 --server.address=127.0.0.1 >"$tmp/marketing.log" 2>&1 &
pids="$!"
MARKETING_TOKEN="$key" MARKETING_URL=http://127.0.0.1:19083 SESSION_TOKENS="$user1,$user2" DEMO_FAULTS=true \
SPRING_DATASOURCE_URL="$url" SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD="$dbpass" OTEL_SERVICE_NAME=agent-app \
java "$agent" -jar code/agent-app/target/agent-app.jar --spring.profiles.active=demo --server.port=19080 --server.address=127.0.0.1 >"$tmp/app.log" 2>&1 &
pids="$pids $!"
ready() {
  for i in $(seq 1 80); do
    if grep -q 'Started .*Application' "$tmp/$1.log" && curl -fsS "http://127.0.0.1:$2/actuator/health/readiness" >/dev/null; then return; fi
    if grep -q 'Application run failed' "$tmp/$1.log"; then break; fi
    sleep 1
  done
  tail -25 "$tmp/$1.log"
  exit 1
}
ready app 19080
ready marketing 19083
auth=$(sed -n "s/^LF_AUTH='\(.*\)'$/\1/p" deploy/local/.env)
test -n "$auth"
# 等 agent-app 的 Flyway 建表完成再授权。评分进程不能修改原始反馈。
workerpass=$(token)
docker exec -i "$db" psql -v ON_ERROR_STOP=1 -U postgres <<SQL
CREATE USER score_worker PASSWORD '$workerpass';
GRANT SELECT ON feedback_event,score_outbox TO score_worker;
GRANT UPDATE (attempts,due_at,delivered_at) ON score_outbox TO score_worker;
SQL
LF_AUTH="$auth" LF_BASE=http://127.0.0.1:13000 SCORE_DB_URL="$url" SCORE_DB_USER=score_worker SCORE_DB_PASSWORD="$workerpass" \
java -jar code/obs-control/target/obs-control.jar --spring.profiles.active=scores --server.port=19081 --server.address=127.0.0.1 >"$tmp/scores.log" 2>&1 &
pids="$pids $!"
ready scores 19081
# 手动调试模式不注入请求，凭据保存在权限 0600 的临时文件中。
if [ "${1:-}" = serve ]; then
  printf 'SESSION_TOKEN=%s\n' "$user1" > "$tmp/client.env"
  echo "READY http://127.0.0.1:19080 — client.env in $tmp"
  trap 'exit 0' INT TERM
  while :; do
    for service in $pids; do kill -0 "$service" || exit 1; done
    sleep 2
  done
fi
USER_ONE="$user1" USER_TWO="$user2" APPROVER="$approver" OPERATOR="$operator" python3 -u code/next.py
