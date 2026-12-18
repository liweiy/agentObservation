#!/bin/sh
# 仅限独立 kind 开发集群。应用和评分进程使用不同的数据库账号。
set -eu
cd "$(dirname "$0")/../../.."
umask 077
ctx=kind-agent-dev
ops_kube() { kubectl --context "$ctx" -n agent-dev "$@"; }
test "$(kubectl config current-context)" = "$ctx" || { echo "Expected $ctx" >&2; exit 1; }
dir="${OPS_SECRET_DIR:-$HOME/.config/ops-agent/kind-agent-dev}"
mkdir -p "$dir"
chmod 700 "$dir"
if [ ! -f "$dir/agent-db" ]; then
  # 只允许资源不存在，集群连接失败或无查询权限时立即停止。
  existing=$(ops_kube get secret/agent-db pvc/agent-db secret/marketing-auth secret/session-auth secret/sandbox-approval secret/langfuse-export secret/score-worker --ignore-not-found -o name)
  if [ -n "$existing" ]; then
    echo "Existing database detected. Restore the original secret directory." >&2
    exit 1
  fi
  : "${LF_BASE:?Set LF_BASE to a Langfuse URL reachable from Pods}"
  : "${LF_PUBLIC_KEY:?Missing project public key}"
  : "${LF_SECRET_KEY:?Missing project secret key}"
  case "$LF_BASE" in
    *localhost*|*127.0.0.1*|*/) echo "Invalid LF_BASE" >&2; exit 1 ;;
    https://*|http://*.svc:*|http://*.svc.cluster.local:*) ;;
    *) echo "Use HTTPS or an internal Service URL" >&2; exit 1 ;;
  esac
  generate_token() { openssl rand -hex 24; }
  printf 'token=%s\n' "$(generate_token)" >"$dir/marketing-auth"
  printf 'tokens=%s\n' "$(generate_token)" >"$dir/session-auth"
  printf 'OPERATOR_TOKEN=%s\nAPPROVER_TOKEN=%s\n' "$(generate_token)" "$(generate_token)" >"$dir/sandbox-approval"
  printf 'LF_BASE=%s\nLF_AUTH=Basic %s\n' "$LF_BASE" "$(printf '%s:%s' "$LF_PUBLIC_KEY" "$LF_SECRET_KEY" | openssl base64 -A)" >"$dir/langfuse-export"
  {
    cat "$dir/langfuse-export"
    printf 'SCORE_DB_URL=jdbc:postgresql://agent-postgres:5432/agent\nSCORE_DB_USER=score_worker\nSCORE_DB_PASSWORD=%s\n' "$(generate_token)"
  } >"$dir/score-worker"
  printf 'password=%s\n' "$(generate_token)" >"$dir/agent-db"
fi
unset LF_PUBLIC_KEY LF_SECRET_KEY
ops_kube apply -f deploy/overlays/dev/namespace.yaml
for name in agent-db marketing-auth session-auth sandbox-approval langfuse-export; do
  test -s "$dir/$name"
  ops_kube create secret generic "$name" --from-env-file="$dir/$name" --dry-run=client -o yaml | ops_kube apply -f -
done
# 首次部署时暂不提供 score-worker，等应用迁移完成才启动评分。
ops_kube apply -k deploy/overlays/next
ops_kube rollout status deploy/agent-postgres --timeout=300s
ops_kube rollout status deploy/agent-app --timeout=300s
pass=$(sed -n 's/^SCORE_DB_PASSWORD=//p' "$dir/score-worker")
printf '%s' "$pass" | grep -Eq '^[a-f0-9]{48}$' || exit 1
ops_kube exec -i deploy/agent-postgres -- psql -U agent -d agent -v ON_ERROR_STOP=1 <<SQL
DO \$\$
BEGIN
 IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='score_worker') THEN
   CREATE USER score_worker PASSWORD '$pass';
 END IF;
END \$\$;
GRANT SELECT ON feedback_event,score_outbox TO score_worker;
GRANT UPDATE (attempts,due_at,delivered_at) ON score_outbox TO score_worker;
SQL
ops_kube create secret generic score-worker --from-env-file="$dir/score-worker" --dry-run=client -o yaml | ops_kube apply -f -
for app in marketing-service obs-control eval-worker tempo otel-collector; do
  ops_kube rollout status "deploy/$app" --timeout=300s
done
ops_kube get pods,svc,pvc
