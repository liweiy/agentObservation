#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
dir=${REPORT_DIR:-reports/w9}
file=${SNAPSHOT:-$(cat code/fixtures/current)}
export BUILD_VERSION=$(shasum -a 256 code/marketing-service/target/marketing-service.jar code/agent-app/target/agent-app.jar code/eval-worker/target/eval-worker.jar | shasum -a 256 | cut -c1-16)
unset SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD
export SESSION_TOKENS=$(openssl rand -hex 24)
export MARKETING_TOKEN=$(openssl rand -hex 24)
export OPERATOR_TOKEN=$(openssl rand -hex 24)
export APPROVER_TOKEN=$(openssl rand -hex 24)
log=$(mktemp)
java -jar code/marketing-service/target/marketing-service.jar --spring.profiles.active=sandbox --server.address=127.0.0.1 --server.port=19083 >"$log" 2>&1 &
pid=$!
applog=$(mktemp)
DEMO_FAULTS=true MARKETING_URL=http://127.0.0.1:19083 java -jar code/agent-app/target/agent-app.jar --spring.profiles.active=demo --server.address=127.0.0.1 --server.port=19080 >"$applog" 2>&1 &
agent=$!
trap 'kill "$pid" "$agent" 2>/dev/null || true' EXIT
for i in $(seq 1 60); do
  kill -0 "$pid" "$agent" || exit 20
  if grep -q "Started AgentAppApplication" "$applog" && grep -q 'Started MarketingServiceApplication' "$log"; then break; fi
  sleep 1
done
evaluate() {
  java -jar code/eval-worker/target/eval-worker.jar regression "$file" "$dir" "$1" "$2"
}
# 负向演练的成功条件是收到指定的非零退出码，最后仍须通过正常候选。
if [ "${1:-}" = exercise ]; then
  for spec in '40 broken 10' '1 fixed 20' '40 judge-failure 20'; do
    set -- $spec
    actual=0
    evaluate "$1" "$2" || actual=$?
    test "$actual" = "$3" || exit 1
  done
fi
evaluate 40 "${GATE_MODE:-fixed}"
