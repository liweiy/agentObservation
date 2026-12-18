# W1 隔离集群实验

> [完整 next 部署路径](../../../docs/Kubernetes.md)。以下为分阶段参考。

沿用 dev 的四个服务镜像，先按照根 README 构建并导入，再覆盖 agent-app。需要默认 StorageClass 和独立命名空间。应用未鉴权，禁止暴露到公网。

## Langfuse

可复用独立的开发项目。若本地自托管，安装 Helm 后按官方 https://langfuse.com/self-hosting/deployment/kubernetes-helm 核对 Chart 版本与前置依赖。按该版本 values 在仓库外配置 salt、encryptionKey、NextAuth secret、PostgreSQL、ClickHouse、Redis 及 S3 的随机凭据。设置 LANGFUSE_CHART_VERSION 和 LANGFUSE_PRIVATE_VALUES 后从项目根目录执行以下命令。

```bash
helm repo add langfuse https://langfuse.github.io/langfuse-k8s
helm repo update langfuse
helm upgrade --install langfuse langfuse/langfuse --kube-context kind-agent-dev \
  --namespace obs-dev --create-namespace --version "$LANGFUSE_CHART_VERSION" \
  -f deploy/helm/langfuse-values.yaml -f "$LANGFUSE_PRIVATE_VALUES" --wait --timeout 20m
```

通过端口转发访问 Web，创建开发项目。LF_BASE 指向 Collector 可访问的 Web 根地址，无尾斜杠，不能填本机 localhost。外部密钥管理工具在 agent-dev 下提供两个 Secret。agent-db 包含 password，langfuse-export 包含 LF_BASE 和 LF_AUTH，后者值为 Basic、一个空格和 publicKey:secretKey 的 Base64。仅 Collector 引用后一个 Secret。

## 部署

```bash
make verify
make otel-w1
docker build -f code/Dockerfile.w1 -t agent-app:w1 code
kind load docker-image agent-app:w1 --name agent-dev
kubectl --context kind-agent-dev apply -k deploy/overlays/w1
kubectl --context kind-agent-dev -n agent-dev rollout status deploy/otel-collector
kubectl --context kind-agent-dev -n agent-dev rollout status deploy/agent-app
kubectl --context kind-agent-dev -n agent-dev port-forward svc/agent-app 8088:8080
```

运行根 README 的请求，记录 messageId 和 traceId。按 traceId 在项目 Traces 查询，核验父子关系与用量。也可用独立验证身份访问 GET /api/public/traces/{traceId}。在隔离集群重启 agent-app 后重新转发端口，GET /v1/messages/{messageId} 必须返回原 traceId。仅当远端查询也返回同一 ID 时端到端通过。401 查项目和认证，404 查路径，超时查 Service、DNS、Collector 队列与 Langfuse Worker。禁止输出密钥。
