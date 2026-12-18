# 开发集群覆盖层

> [完整安装、Secret 初始化和监控](../../../docs/Kubernetes.md)。以下为分阶段参考。

继承 w1 的数据库和密钥要求。先执行 make otel-w1 和 mvn -f code/pom.xml package，再从根目录用 code/Dockerfile.next 构建 agent-app、marketing-service、obs-control，分别传 --build-arg MODULE=模块名，镜像名为模块名:next。导入 dev 集群，并按 w1 构建 eval-worker:dev。

agent-dev 中另需 marketing-auth(token)、session-auth(tokens)、sandbox-approval(OPERATOR_TOKEN、APPROVER_TOKEN)、score-worker(SCORE_DB_URL、SCORE_DB_USER、SCORE_DB_PASSWORD、LF_AUTH、LF_BASE)。初始化迁移后给评分账号授予 code/next.sh 所列最小权限。营销沙箱账本默认 H2，Pod 重启清空。不要将真实发放凭据注入沙箱。

kubectl kustomize deploy/overlays/next 检查清单。alerts.yaml 需已有 Prometheus Operator 和抓取配置，按环境单独应用，先核对自监控指标名。local.yaml 为本机 Compose 增量文件，用法见根 Makefile。
