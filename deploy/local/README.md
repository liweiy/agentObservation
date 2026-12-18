# 本机 Langfuse 验收

从项目根目录执行。需 Docker Compose v2+、Java 21、Maven、Python 3、OpenSSL、curl、kubectl 和 shasum。

```sh
make verify && make otel-w1
sh deploy/local/up.sh
sh deploy/local/verify.sh
```

首次启动会创建权限为 600 的 deploy/local/.env。登录 http://localhost:13000 使用 admin@opscopilot.local，登录密码是该文件中 LOGIN 的值。请妥善保管此文件，不要提交或在聊天中粘贴。已有数据库时不要重新生成凭据。Web 和 Collector 只发布本机回环端口 13000、14318。项目名 Agent-W1。

verify.sh 临时启动带 Java Agent 的 demo JVM，向 /chat 发送合成问题，检查业务 Span 唯一性，使用文件 H2 重启回查消息。随后从 Langfuse 公共 API 轮询同一 Trace ID，检查四个业务 Span 的父子关系、模型类型与合成 token 数。首次查询可能暂时 404，等待 Worker 消费。测试 JVM 在结束时退出。

手动运行更长时间的应用可使用以下命令。仅向隔离开发环境发送合成数据。

```sh
OTEL_SERVICE_NAME=agent-app OTEL_METRICS_EXPORTER=none OTEL_LOGS_EXPORTER=none \
OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:14318 \
java -javaagent:code/target/otel/opentelemetry-javaagent-2.15.0.jar \
  -jar code/agent-app/target/agent-app.jar --spring.profiles.active=demo --server.address=127.0.0.1
```

本地服务使用 ops-w1 Compose 项目，与已有 k3d 隔离。通过 docker compose -f deploy/local/compose.yaml ps 检查状态。完成实验后运行 docker compose -f deploy/local/compose.yaml stop 释放资源，再执行 up.sh 恢复。保留数据卷和 .env。Collector 复用 deploy/overlays/w1/collector-config.yaml，Langfuse API 凭据不进入 Java 应用。
