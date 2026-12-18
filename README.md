# AI Agent 可观测工程

Java 21、Spring Boot 3.5.14、Spring AI 1.1.7、OpenTelemetry API、Micrometer Prometheus。参见 [工程指南](AI规划方案/AI-Agent可观测工程实施指南.md) 和 [协作约定](agents.md)。

## 本地运行

在项目根目录执行，首次使用 Wrapper 需下载 Maven 3.9.9。已有 Maven 3.9.x 可直接执行 mvn -f code/pom.xml clean verify。

```bash
(cd code && ./mvnw clean verify)
java -jar code/agent-app/target/agent-app.jar --spring.profiles.active=demo --server.address=127.0.0.1
```

另开终端验证。预期返回「7 天内。」和 P1/v2#1。其他主题返回「暂无有效依据」。未挂载 OpenTelemetry Java Agent 时 traceId 为空。

```bash
curl -fsS http://127.0.0.1:8088/v1/turns -H 'Content-Type: application/json' -d '{"text":"标准版几天内能退款？"}'
curl -fsS http://127.0.0.1:8088/actuator/health/readiness
curl -fsS http://127.0.0.1:8088/actuator/prometheus | grep agent_turns_total
```

| 模块 | 本机端口 | 当前能力 |
|---|---|---|
| agent-app | 8088 | demo 下提供同步问答、关键词匹配、模型桩、业务 Span 与请求计数 |
| obs-control | 8081 | 控制服务入口 |
| eval-worker | 8082 | 评估服务入口 |
| marketing-service | 8083 | 营销服务入口 |
| telemetry-lib | 无 | 同步 Span 封装 |

其他服务用 java -jar code/模块名/target/模块名.jar 单独启动。四个服务均暴露 Actuator 健康探针与 Prometheus 端点。默认未启用 demo。W1 提供 PostgreSQL、OpenAI 兼容接口和 OTLP 配置。接口未鉴权，仅限隔离环境。

## 本地 kind 部署

前置条件为已构建 JAR、Docker、kubectl 和名为 agent-dev 的独立 kind 集群。以下命令在根目录运行。容器内均使用 8080，通过 ClusterIP 访问。

```bash
kubectl kustomize deploy/overlays/dev
for module in agent-app obs-control eval-worker marketing-service; do
  docker build --build-arg MODULE="$module" -t "$module:dev" code || exit 1
  kind load docker-image "$module:dev" --name agent-dev || exit 1
done
kubectl --context kind-agent-dev apply -k deploy/overlays/dev
kubectl --context kind-agent-dev -n agent-dev rollout status deployment/agent-app
kubectl --context kind-agent-dev -n agent-dev port-forward service/agent-app 8088:8080
```

重复加载同名 dev 镜像后需滚动重启对应 Deployment。端口转发前先停止占用 8088 的本机服务。开发清单启用未鉴权的演示接口，仅用于隔离环境。

## 第 1 周

- `make demo-w1` 离线执行四种对照实验，更新 [证据目录](reports/w1/)。Trace 只存在于内存导出器中。
- `make verify && make otel-w1 && sh code/smoke-w1.sh` 构建、渲染 K8s 清单、校验 Java Agent 下载摘要、启动本地 JVM 并验证重启后回查。需要 kubectl、Maven、curl 与 shasum。日志和数据库留在输出的临时目录。
- [观测契约](reports/w1/telemetry-contract.md) · [部署与 Langfuse 验收](deploy/overlays/w1/README.md) · [设计决定](reports/w1/ADR-001.md)

POST /chat 与 /v1/turns 共用实现。demo 模式允许 scenario 取 NORMAL、MODEL_TIMEOUT、EMPTY_EVIDENCE 或 INVALID_JSON_RETRY。分别模拟正常、超时、零命中仍作答和首次结构错误。桩用量为合成值。普通无命中请求直接拒答。GET /v1/messages/{messageId} 仅在 demo 下提供元数据回查。

```bash
curl -i http://127.0.0.1:8088/chat -H 'Content-Type: application/json' -d '{"text":"标准版退款","scenario":"MODEL_TIMEOUT"}'
curl -N http://127.0.0.1:8088/chat -H 'Content-Type: application/json' -d '{"text":"标准版退款","stream":true}'
```

demo 将完整结果分段发送。live 在 stream=true 时转发供应商 SSE 增量，需支持 stream_options.include_usage，首个非空内容到达后不再自动重试。写出断连时记录 cancelled。默认使用进程内 H2，持久化实验可设置 SPRING_DATASOURCE_URL 为文件型 H2，或设置 PostgreSQL 的 SPRING_DATASOURCE_URL、SPRING_DATASOURCE_USERNAME 和 SPRING_DATASOURCE_PASSWORD。

live 模式使用 DB_URL（JDBC）、DB_USER、DB_PASSWORD、MODEL_ENDPOINT（完整 HTTPS Chat Completions URL）、MODEL_NAME、MODEL_API_KEY。经密钥管理注入后以 --spring.profiles.active=live 启动，禁止故障注入。调用会向指定供应商发送问题和检索片段。仅使用已授权的测试数据。语料为 Flyway 初始化的小型合成产品库，按产品和政策关键词检索，引用代表检索来源，不保证模型忠实度。

在完成 make verify 和 make otel-w1 后运行 `sh code/smoke-docker-w1.sh` 可复验 PostgreSQL 重启回查。设置 WITH_COLLECTOR=1 会额外校验 Collector 配置，并通过本地 debug exporter 核对 Trace ID。需要 Docker、openssl 和相应镜像，脚本会清理本次临时容器。远端 Langfuse 需另行验收。

## 本机 Langfuse

[启动、登录与回查](deploy/local/README.md) · [Collector 端到端验收](reports/w1/langfuse.md)

## 第二周 · 提示词对照

启动 [本地 Langfuse](deploy/local/README.md) 后执行 `make demo-w2`。需 Python 3.9+。脚本在 127.0.0.1:18988 启动临时 demo 服务，交替执行 20 对请求和 4 条诊断请求，按 Trace ID 回查 Langfuse 并更新 [对照报告](reports/w2/prompt-experiment.md)、[重复分析](reports/w2/repeated-calls.md) 和 reports/w2/ledger.json。重复执行保留 Langfuse 历史，覆盖本地报告。

常驻 demo 可通过以下命令验证组合筛选。live 禁用实验参数与查询入口。设置 PROMPT_VERSION=v2 并重启可切换到候选，回滚使用 v1。新增提示词需同步更新 prompts/refund/manifest.properties。配置 BUILD_VERSION、APP_ENV 标识发布和环境。

```bash
curl -fsS http://127.0.0.1:8088/chat -H 'Content-Type: application/json' -d '{"text":"标准版退款","scenario":"INVALID_JSON_RETRY","experiment":{"id":"w2-local","arm":"B","sample":"s01"}}'
curl -fsS 'http://127.0.0.1:8088/v1/runs?arm=B&model=demo-stub&prompt_version=v2&flag=retry'
```

[观测契约与计费](reports/w2/telemetry-contract.md) · [实验门槛](reports/w2/plan.md)

若 Langfuse 暂时繁忙，可使用 `python3 code/w2.py --resume` 仅重跑最近一次回查。断点位于 code/target/w2-replay.json。实验 JVM 关闭 JDBC 自动埋点，避免账本查询自身生成大量 Span。普通服务不受此设置影响。live 首个非空内容延迟见 app.ttft_us，最终用量由供应商 usage 块提供。未配置真实价格时不估算费用。
