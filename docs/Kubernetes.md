# Kubernetes 与可选监控安装

[说明书](项目说明书.md) · [已实测的本机部署](部署手册.md)

本文面向独立 kind 开发集群。现有清单已通过 Kustomize 渲染。集群实装、Helm 和告警投递需要在你的目标集群验收。不要在现用生产集群执行本教程。

## 1. 依赖边界

| 覆盖层 | 新增资源 | 如何选择 |
|---|---|---|
| dev | agent-dev、4 个 Java Deployment 和 ClusterIP | 无外部平台时，先跑 H2 模型桩，未挂 Java Agent |
| w1 | 业务 PostgreSQL、1 Gi PVC、Collector、Java Agent | 单后端接入，需要 Langfuse 项目与数据库密码 |
| next | 在 w1 上增加 Tempo、营销查询、评分服务、令牌 | 推荐。直接 apply 这一层即可，无需预先 apply dev 和 w1 |

**Langfuse Web 和 Worker 不包含在这三个覆盖层里**。需要先准备一个 Pod 能访问的 Langfuse 实例。全量本机示例使用 Compose 自托管，Kubernetes 可复用经批准的 HTTPS 开发项目，或按第 2 节在集群另建实例。宿主机 127.0.0.1:13000 只在宿主机可达，不能作为 Pod 的 LF_BASE。切勿为方便把开发平台直接暴露到公网。

## 2. 准备独立集群和 Langfuse

先满足[部署手册](部署手册.md)的工具要求，并安装 [kind](https://kind.sigs.k8s.io/docs/user/quick-start/) 和 [Helm](https://helm.sh/docs/intro/install/)。需要更多内存才能在同一集群同时部署 Langfuse、监控和应用。没有足够资源时复用已有 HTTPS 开发平台。以下命令基于 Bash，均从项目根目录运行。

```bash
kind get clusters
# 仅在不存在 agent-dev 时创建
kind create cluster --name agent-dev --wait 180s
kubectl config current-context
kubectl --context kind-agent-dev get nodes
kubectl --context kind-agent-dev get storageclass
```

预期为 kind-agent-dev、节点 Ready、至少一个带 default 的动态 StorageClass。已有同名集群时先确认用途，避免更改其他人的资源。执行后续命令前自行选定独立开发上下文。下文脚本会校验上下文。

### 路线 A · 已有平台

在专用开发项目的 Settings → API Keys 创建项目公私钥。确认平台启用了 OTLP HTTP 接收和评分 API。检查出站 DNS、TLS 信任和防火墙。另一个验证身份需要读取 traces 与 scores。可从可达位置执行下列只读检查，临时 Pod 退出后自动删除。

```bash
read -r -p '开发平台 HTTPS 根地址，不含尾斜杠: ' LF_BASE
export LF_BASE
kubectl --context kind-agent-dev run lf-probe --rm -i --restart=Never \
  --image=curlimages/curl:8.12.1 -- -fsS "$LF_BASE/api/public/health"
```

返回健康 JSON 后继续第 3 节。若托管平台禁用了健康接口，须另外核验域名、证书和项目 API 权限。不要把带密钥的 URL 作为参数。

### 路线 B · 在隔离集群自托管

平台由独立 Helm release 管理。[仓库中的 values](../deploy/helm/langfuse-values.yaml) 仅提供本机访问地址和缩容建议，不含可直接安装的凭据。Chart 的 Secret 名称、依赖和 CRD 随版本变化。要先选官方支持版本，再使用同版本的完整 values 和 [官方 Kubernetes 说明](https://langfuse.com/self-hosting/deployment/kubernetes-helm)。不要将 Chart 版本和应用版本混用。

```bash
helm repo add langfuse https://langfuse.github.io/langfuse-k8s
helm repo update langfuse
helm search repo langfuse/langfuse --versions | head
read -r -p '输入上表确认过的 Chart 版本: ' LANGFUSE_CHART_VERSION
export LANGFUSE_CHART_VERSION
umask 077
DIR="$HOME/.config/ops-agent/lf-$LANGFUSE_CHART_VERSION"
mkdir -p "$DIR"
helm show chart langfuse/langfuse --version "$LANGFUSE_CHART_VERSION"
helm show values langfuse/langfuse --version "$LANGFUSE_CHART_VERSION" > "$DIR/defaults.yaml"
export LANGFUSE_PRIVATE_VALUES="$DIR/private.yaml"
```

先核对该版本声明的 Kubernetes 最低版本和依赖。若要求先安装 cert-manager 或 ClickHouse Operator，按该版本要求安装并确认 CRD Established。按 defaults.yaml 的实际键名在 private.yaml 中设置下列字段，使用该 Chart 支持的 existingSecret 优先。每个密码使用独立的 `openssl rand -hex 32` 输出，保存在权限 600 的文件或密钥管理系统中。

| 组件 | 需要填入或核对 |
|---|---|
| Langfuse | salt、32 字节十六进制 encryptionKey、NextAuth secret、访问 URL。仅通过本机转发时用 http://localhost:3000 |
| PostgreSQL | 独立库、用户名、密码、持久卷；不要复用业务库。外置时还要提供迁移连接 |
| ClickHouse | HTTP 端点与 native 迁移端点、用户、密码、单节点或集群对应配置、持久卷 |
| Redis / Valkey | 地址、密码、禁止淘汰，Web 和 Worker 共用队列 |
| S3 / MinIO | bucket、region、endpoint、路径风格、访问与写入凭据、持久卷。确保 Worker 能读 Web 写入的对象 |

```bash
chmod 600 "$LANGFUSE_PRIVATE_VALUES"
helm template langfuse langfuse/langfuse --namespace obs-dev \
  --version "$LANGFUSE_CHART_VERSION" -f deploy/helm/langfuse-values.yaml \
  -f "$LANGFUSE_PRIVATE_VALUES" >/dev/null
helm upgrade --install langfuse langfuse/langfuse --kube-context kind-agent-dev \
  -n obs-dev --create-namespace --version "$LANGFUSE_CHART_VERSION" \
  -f deploy/helm/langfuse-values.yaml -f "$LANGFUSE_PRIVATE_VALUES" --wait --timeout 20m
kubectl --context kind-agent-dev -n obs-dev get pods,svc,pvc
read -r -p '上表 Web Service 名称: ' WEB_SERVICE
read -r -p '上表 Web Service 端口: ' WEB_PORT
export LF_BASE="http://$WEB_SERVICE.obs-dev.svc:$WEB_PORT"
kubectl --context kind-agent-dev -n obs-dev port-forward "svc/$WEB_SERVICE" "3000:$WEB_PORT"
```

保留转发终端，在浏览器访问 http://localhost:3000，创建初始账号、组织、项目和 API Key。另开终端重新设置 LF_BASE 为上一步对应的集群内地址。开发内网 HTTP 使用 Basic 认证，真实环境请启用 TLS。若需要固定版本、开箱即用的单机依赖，请用 [Compose 配置](../deploy/local/compose.yaml)。此处不假定任意版本的 Chart 都能用同一份私有配置。

## 3. 构建并导入全部镜像

```bash
set -e
make verify
make otel-w1
for module in agent-app marketing-service obs-control; do
  docker build -f code/Dockerfile.next --build-arg MODULE="$module" -t "$module:next" code
  kind load docker-image "$module:next" --name agent-dev
done
docker build -f code/Dockerfile --build-arg MODULE=eval-worker -t eval-worker:dev code
kind load docker-image eval-worker:dev --name agent-dev
kubectl kustomize deploy/overlays/next | grep 'image:'
```

核对 3 个 :next、eval-worker:dev、postgres:16-alpine、otel/opentelemetry-collector-contrib:0.123.0、grafana/tempo:2.7.2。节点不能访问镜像仓库时，在联网机器下载后以相同标签导入。每个 Java 容器由 SERVER_PORT 覆盖为 8080。eval-worker 在集群只启动管理服务。回归脚本默认使用本机回环地址和临时应用，在开发机或 CI 上执行。

## 4. 初始化 Secret、持久卷和数据库授权

以下辅助脚本仅针对**全新的 next 开发环境**。若已有 w1 数据库或 PVC，它会拒绝生成一套不同的密码。升级时先核对原密码、备份数据库、沿用旧 Secret。不要删除卷来绕过检查。

```bash
test -n "$LF_BASE"
read -rs -p 'Langfuse Project Public Key: ' LF_PUBLIC_KEY; echo
read -rs -p 'Langfuse Project Secret Key: ' LF_SECRET_KEY; echo
export LF_PUBLIC_KEY LF_SECRET_KEY LF_BASE
sh deploy/overlays/next/bootstrap.sh
unset LF_PUBLIC_KEY LF_SECRET_KEY
```

[bootstrap.sh](../deploy/overlays/next/bootstrap.sh) 只写 kind-agent-dev 下的 agent-dev 命名空间。脚本会在本机 `$HOME/.config/ops-agent/kind-agent-dev` 保存受限凭据，可用 OPS_SECRET_DIR 指定新的仓库外安全目录。**不要提交、展示或复制到报告中**。再次执行沿用这些文件。开发版首次安装使用同一项目密钥构造两个 Secret；生产需分离投递权限。

| Secret | 字段 | 使用方 |
|---|---|---|
| agent-db | password | agent-postgres 与 agent-app |
| session-auth | tokens | agent-app，随机值代表用户，不是业务 SSO |
| marketing-auth | token | agent-app 与 marketing-service |
| sandbox-approval | OPERATOR_TOKEN、APPROVER_TOKEN | 只有 marketing-service，可分别对接两个演练身份 |
| langfuse-export | LF_BASE、LF_AUTH | Collector，认证值是 Basic 加空格和 Base64(public:secret) |
| score-worker | SCORE_DB_URL、SCORE_DB_USER、SCORE_DB_PASSWORD、LF_BASE、LF_AUTH | obs-control |

应用库 agent 由 PostgreSQL 首次启动创建，agent-app 启动运行 Flyway。等 V3 表创建完成后，脚本创建受限数据库用户 score_worker 并授予两张表的 SELECT 和发件箱三个字段的 UPDATE。最后创建 score-worker Secret。之前 obs-control 短暂显示 CreateContainerConfigError 属于首次启动顺序。其他 Pod 持续异常请查 Events。脚本不轮换已存在的数据库账号密码。

## 5. 验收、升级与回退

```bash
kubectl --context kind-agent-dev -n agent-dev get deploy,pod,pvc,svc
kubectl --context kind-agent-dev -n agent-dev port-forward svc/agent-app 19080:8080
```

在第二个终端执行以下命令。

```bash
curl -fsS http://127.0.0.1:19080/actuator/health/readiness
curl -fsS http://127.0.0.1:19080/chat -H 'Content-Type: application/json' -d '{"text":"标准版退款期"}'
DIR="${OPS_SECRET_DIR:-$HOME/.config/ops-agent/kind-agent-dev}"
SESSION_TOKEN=$(sed -n 's/^tokens=//p' "$DIR/session-auth") python3 deploy/local/session-demo.py
kubectl --context kind-agent-dev -n agent-dev exec deploy/agent-postgres -- \
  psql -U agent -d agent -c 'SELECT event_id,attempts,delivered_at FROM score_outbox ORDER BY due_at DESC LIMIT 5'
```

应有 7 个 Deployment 就绪、PVC Bound、单轮 7 天、会话末轮 80.00、评分 delivered_at 非空。按本次 traceId 登录实际 Langfuse 项目查询。再在独立终端运行 `kubectl --context kind-agent-dev -n agent-dev port-forward svc/tempo 13200:3200`，使用 `curl -fsS "http://127.0.0.1:13200/api/traces/$TRACE_ID"`，TRACE_ID 取会话最后一轮。不要与本机 Compose 同时占用 13200。

集群默认关闭 DEMO_FAULTS，不能直接运行绑定本机与故障注入的 next.py。修改代码后重复第 3 节。相同标签重新导入需要对相应 Deployment 做 rollout restart，随后 rollout status。更可靠的交付使用不可变标签或摘要，保留上一版配置和镜像。回退时恢复旧清单与兼容镜像；同标签下 rollout undo 不能保证恢复旧内容。Flyway 不自动回滚。先确认数据库兼容性，保留 PVC。模拟审批账本是内存 H2，重启后清空。

## 6. 可选的 Prometheus / Grafana

Java 应用提供 /actuator/prometheus。Langfuse 与 Tempo 不依赖 Prometheus。下面安装独立监控栈，不自动向外部联系人发送消息。已有 Operator 时要复用现有 release 的选择器，避免重复部署。

```bash
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm repo update prometheus-community
helm search repo prometheus-community/kube-prometheus-stack --versions | head
read -r -p '选择并记录兼容的 Chart 版本: ' MON_VERSION
helm upgrade --install ops-monitor prometheus-community/kube-prometheus-stack \
  --kube-context kind-agent-dev --version "$MON_VERSION" -n monitoring --create-namespace \
  --set prometheus.prometheusSpec.podMonitorSelector.matchLabels.release=ops-monitor \
  --set prometheus.prometheusSpec.ruleSelector.matchLabels.release=ops-monitor --wait --timeout 15m
kubectl --context kind-agent-dev apply -f deploy/overlays/next/monitoring.yaml
kubectl --context kind-agent-dev apply -f deploy/overlays/next/alerts.yaml
kubectl --context kind-agent-dev -n agent-dev label prometheusrule ops-quality release=ops-monitor --overwrite
kubectl --context kind-agent-dev -n monitoring get svc
kubectl --context kind-agent-dev -n monitoring port-forward svc/ops-monitor-grafana 13001:80
```

在 http://localhost:13001 登录，用 Chart 配置的管理员身份。若使用默认 Secret，可在可信终端用 `kubectl --context kind-agent-dev -n monitoring get secret ops-monitor-grafana -o jsonpath='{.data.admin-password}' | openssl base64 -d -A` 查看初始密码，登录后轮换。禁止粘贴到日志。确认 Prometheus 自定义资源的 podMonitorNamespaceSelector、ruleNamespaceSelector 覆盖 agent-dev。检查 Prometheus Targets 中四个 Java 端点为 UP。Grafana Explore 选择 Prometheus，先发一次问答再查 `sum by (outcome) (agent_turns_total)`。可另加 Tempo 数据源，URL 为 http://tempo.agent-dev.svc:3200。

[PodMonitor](../deploy/overlays/next/monitoring.yaml) 抓取 Java 指标。[规则](../deploy/overlays/next/alerts.yaml) 中前两条对应筛选漂移、负反馈。第三条依赖 Collector 自监控，默认未暴露给集群抓取。若需启用，按下节步骤补充采集。未配置 Alertmanager 路由时只在 Prometheus 查看规则状态，不能据此宣称通知送达。

## 7. 补充 Collector 自监控

已安装 Operator 和 next 后再执行。monitored 继承 next，替换 Collector 配置，增加 8888 端口与 PodMonitor。若已定制 next 的导出器，请同步更新 monitored/collector.yaml，防止覆盖定制参数。

```bash
kubectl kustomize deploy/overlays/monitored >/dev/null
kubectl --context kind-agent-dev apply -k deploy/overlays/monitored
kubectl --context kind-agent-dev -n agent-dev rollout status deployment/otel-collector
kubectl --context kind-agent-dev -n agent-dev port-forward deployment/otel-collector 18888:8888
```

另一个终端执行 `curl -fsS http://127.0.0.1:18888/metrics | grep -E 'otelcol_exporter_(send_failed|sent)_spans'`。先产生流量，确认实际暴露的指标名及是否包含 _total 后缀，按实际版本调整 alerts.yaml 并重新应用。确认 PodMonitor 被选中、Collector 目标为 UP、三条规则在 Prometheus 规则页均可见。以后更新部署时继续使用 monitored 覆盖层，避免 next 把自监控配置还原。
