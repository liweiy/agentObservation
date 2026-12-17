# AI Agent 可观测性 9 周落地实现计划（Java + Kubernetes）

> 依据 9 周课程大纲编排，采用 **Java 17/21 + Spring Boot 3.x** 实现 Agent、评估与规则脚本，采用 **Kubernetes + Helm + OpenTelemetry Collector** 完成部署、采集与标准化接入，观测后端以 **Langfuse（自部署）** 为主，配套 Prometheus / Grafana / Tempo 形成完整证据链。
>
> 文档中「基础 / 进阶 / 特色案例」与课程大纲一一对应，每周均给出**技术栈要点、Java 实现步骤、K8s 部署配置、验收标准与产出物**，可按周直接排期开发。

---

## 一、总体目标与实施原则

### 1.1 总体目标

用 9 周时间，把一个 Java 编写的 RAG / Agent 系统，从「只有日志和指标」逐步建设为**可追溯、可评估、可回归、可上线卡点**的完整可观测体系：

```
Trace 打通 → Metadata 与对照 → Session 与反馈 → Dataset 沉淀
→ 分层评估 → OTel 标准化 → 生产治理 → 综合复盘 → CI 回归门禁
```

### 1.2 实施原则

| 原则 | 说明 |
|---|---|
| 证据优先 | 任何质量结论必须能回查到 Trace / Session / Dataset 样本 |
| 单一变量 | 对照实验一次只改一个条件，同一组样本逐例比较 |
| 标准先行 | 第 6 周前完成 GenAI 语义约定改造，避免平台绑定 |
| 分层评估 | 能确定的先用规则脚本判定，模糊的再交给 LLM Judge |
| 默认不采集内容 | 输入/输出消息、工具参数默认关闭，脱敏后按需开启 |
| 版本钉死 | GenAI 语义约定 2026 年仍为 Development，SDK 与属性名必须 pin 版本 |

---

## 二、总体技术栈清单（Java + K8s）

### 2.1 应用与 Agent 开发层

| 类别 | 技术选型 | 用途 |
|---|---|---|
| 基础语言/框架 | Java 17 或 21、Spring Boot 3.3.x、Maven / Gradle | Agent 服务、评估服务、网关服务主体 |
| LLM 编排 | Spring AI 1.x 或 LangChain4j（Java 原生）；Google ADK for Java（可选） | 模型调用、工具调用、RAG 编排、多轮会话 |
| RAG / 检索 | Spring AI VectorStore、Milvus / Qdrant / Elasticsearch、pgvector | 向量检索、文档版本与命中证据 |
| 业务数据库 | PostgreSQL（含 pgvector）、Redis | 会话状态、反馈、样本、缓存 |
| 容错 | Resilience4j（retry / circuit breaker / timeout） | 模型超时、限流、重试治理 |
| 配置与构建 | Spring Config / Nacos、MapStruct、Lombok、Jackson | 配置管理、对象映射、JSON 处理 |

### 2.2 可观测采集与协议层

| 类别 | 技术选型 | 用途 |
|---|---|---|
| 标准 API | OpenTelemetry Java SDK + `opentelemetry-bom`（建议 pin 1.49.0 级别） | Trace / Metric / Context 建模 |
| 自动插桩 | `opentelemetry-javaagent`（Java Agent，零侵入采集 HTTP / JDBC / HTTP Client） | 入口链路、跨服务传播 |
| 语义约定 | `gen_ai.*` 语义约定（GenAI Semantic Conventions，Development 状态，pin commit/版本） | 统一描述模型调用、工具、Agent、Token |
| 导出协议 | OTLP/HTTP（`/api/public/otel/v1/traces`）、gRPC（可选） | 发送 Span 到 Langfuse 与 Collector |
| Langfuse Java 集成 | `langfuse-java`（管理 API：prompts / datasets / scores / reading）；`langfuse-otel-spring-boot-starter`（社区，自动插桩 Spring AI / LangChain4j） | Tracing 走 OTel，管理 API 走 langfuse-java |
| 采集网关 | OpenTelemetry Collector（gateway + daemonset agent 模式） | 接收、批处理、脱敏、采样、扇出多后端 |

### 2.3 存储与后端层

| 类别 | 技术选型 | 用途 |
|---|---|---|
| LLM 可观测主后端 | Langfuse 自部署（v4，OTLP 入口，`x-langfuse-ingestion-version: 4`） | Trace、Observation、Prompt 版本、Dataset、Score |
| Langfuse 依赖 | PostgreSQL、ClickHouse、Redis / Valkey、MinIO（S3 兼容对象存储） | Langfuse 自部署必需组件 |
| 指标与告警 | Prometheus + Alertmanager + Grafana | Token 成本、延迟、质量趋势、漂移告警 |
| 备用 Trace 后端 | Grafana Tempo 或 Jaeger | 标准化链路验证、多后端扇出 |
| 日志 | Loki + Promtail / Grafana Alloy，Logback + MDC | 结构化日志与 TraceId 关联 |

### 2.4 评估与回归层

| 类别 | 技术选型 | 用途 |
|---|---|---|
| 单元测试 | JUnit 5、Mockito、Testcontainers | 规则评估脚本、集成测试 |
| 规则评估 | 自研 RuleEvaluator（Java DSL / SpEL），Jackson Schema 校验 | 查询条件、口径、币种、JSON 合规判定 |
| LLM Judge | Spring AI / LangChain4j 调用评判模型，结构化输出 | 忠实度、相关性、分档评分 |
| 数据集管理 | Langfuse Datasets API（经 `langfuse-java`）+ Git 版本化 JSONL | 样本集结构与版本管理 |
| 回归执行器 | Java Batch / Spring Batch、Quartz 定时任务 | 批量评估、并发控制、费用控制 |

### 2.5 Kubernetes 部署与运维层

| 类别 | 技术选型 | 用途 |
|---|---|---|
| 容器编排 | Kubernetes 1.29+（云厂商 ACK / 自建）、kubectl、Helm 3、Kustomize | 工作负载编排、参数化部署 |
| 网络 | Ingress-NGINX / Traefik、NetworkPolicy、Service（ClusterIP / Headless） | 流量入口、观测隔离 |
| 配置与密钥 | ConfigMap、Secret、Sealed Secrets / External Secrets Operator（Vault） | API Key、数据库凭据管理 |
| 弹性与稳定性 | HPA、PodDisruptionBudget、Requests/Limits、liveness/readiness probe | 容量与可用性 |
| CI/CD | GitLab CI / GitHub Actions、Argo CD（GitOps）、Harbor（镜像仓库） | 构建、发版、回归门禁 |
| 安全合规 | RBAC、OPA/Gatekeeper、Kyverno、审计日志 | 访问控制、脱敏策略、合规审计 |

---

## 三、总体架构设计

```
┌─────────────────────────────────────────────────────────────────────┐
│                        Kubernetes Cluster                            │
│                                                                       │
│  ┌──────────────┐   OTLP    ┌────────────────────┐   OTLP    ┌──────┐ │
│  │ Agent Service│ ────────► │ OTel Collector     │ ────────► │Langfuse││
│  │ (Spring Boot)│           │ (Gateway, DaemonSet)│           │ (v4)  ││
│  └──────┬───────┘           └─────────┬──────────┘           └──────┘ │
│         │ JDBC/HTTP                   │ 扇出                     │       │
│         ▼                             ├──────────► Prometheus/Grafana │
│  ┌──────────────┐                     └──────────► Tempo (备用)       │
│  │ PostgreSQL   │                                                   │
│  │ Redis / MinIO│   ← Langfuse 依赖                                  │
│  └──────────────┘                                                   │
│                                                                       │
│  ┌──────────────────────────────────────────────────────────────┐    │
│  │ Evaluator (Spring Batch) → Dataset / Rule / LLM Judge → Score │    │
│  └──────────────────────────────────────────────────────────────┘    │
└─────────────────────────────────────────────────────────────────────┘
```

**数据流要点**

1. Agent 服务通过 OTel Java Agent + SDK 产生 `gen_ai.*` Span，经 OTLP/HTTP 发送。
2. Collector 统一做**脱敏（redact）、采样（sampling）、批处理、扇出**，同时写入 Langfuse、Prometheus、Tempo。
3. Langfuse 负责 Trace / Dataset / Prompt 版本 / Score 的持久化与查询。
4. Evaluator 定期从 Langfuse 拉取 Dataset 与 Trace，执行规则与 LLM Judge，将 Score 回写 Langfuse 并推送 Grafana 告警。

---

## 四、Week 0：前置准备（建议 2–3 天，不占 9 周课时）

| 项目 | 内容 |
|---|---|
| K8s 集群 | 准备 1.29+ 集群（本地 kind/k3d 或云端 ACK），安装 Helm 3、Ingress 控制器、cert-manager |
| Langfuse 自部署 | Helm 部署 Langfuse v4 + PostgreSQL + ClickHouse + Redis + MinIO，配置 Ingress 与 HTTPS |
| 基础 Agent | 准备一个可运行的 Java RAG Agent（Spring AI / LangChain4j），含入口 `/chat`、检索器、模型调用 |
| OTel 基础依赖 | 引入 `opentelemetry-bom`、`opentelemetry-javaagent`、OTLP exporter；配置 `OTEL_EXPORTER_OTLP_ENDPOINT` 指向 Collector |
| Collector 基线 | 部署 OTel Collector gateway，配置 `otlp/http` receiver、`batch` processor、`debug` + `otlphttp` exporter |
| 凭据管理 | 创建 Langfuse public/secret key 存入 K8s Secret；使用 Sealed Secrets 加密 |
| 验收 | 一条示例请求在 Langfuse UI 可见 Trace（Week 1 会扩展为完整链路） |

---

## 五、分周实现计划

### 第 1 周：Agent 可观测入门与首条 Trace

**课程要点**：1.1 传统监控与 LLM 可观测的差异；1.2 Trace 数据模型（Trace / Span / 模型调用）；1.3 Langfuse 接入；1.4 错误回答的证据追溯。
**关键词**：传统监控 vs Agent 可观测｜入口·检索·模型三类观测点｜正常×异常可对照的 Trace。

#### 技术栈要点
- Spring Boot 3.3 + Spring AI / LangChain4j；OTel Java SDK；`gen_ai.*` 语义约定；Langfuse v4 OTLP 入口；OTel Collector。

#### Java 实现步骤
1. 在 `/chat` 入口、Retriever、模型调用三处分别创建 Span：
   - 入口 Span：`gen_ai.operation.name=invoke_agent`、`gen_ai.agent.name`、`gen_ai.conversation.id`。
   - 检索 Span：`gen_ai.operation.name=execute_tool`、`gen_ai.tool.name=vector_search`，记录 top-k、命中文档 id、检索耗时。
   - 模型 Span：`gen_ai.operation.name=chat`、`gen_ai.request.model`、`gen_ai.usage.input_tokens/output_tokens`（命名与属性参考 pin 的 GenAI 语义约定版本）。
2. 使用 `OtlpHttpSpanExporter` 指向 `http://otel-collector:4318/v1/traces`；若直连 Langfuse，则指向 `${LANGFUSE_BASE_URL}/api/public/otel/v1/traces` 并加 Basic Auth 与 `x-langfuse-ingestion-version: 4`。
3. 用 `Span.setStatus(ERROR)` + `recordException()` 标注异常；对正常/异常各写一条固定用例脚本。
4. 用 `gen_ai.conversation.id` 与 `gen_ai.request.model` 作为「证据」字段，让错误回答能回查到当时的检索文档与模型版本。

#### K8s 部署配置
- 部署 Agent Deployment（2 副本）+ Service；通过 ConfigMap 注入 `OTEL_EXPORTER_OTLP_ENDPOINT`、`OTEL_SERVICE_NAME=agent-rag`。
- OTel Collector 以 Deployment（gateway）部署，`otlp` receiver 监听 4318，exporter 指向 Langfuse。
- Langfuse Secret 以 Volume 挂载，避免明文环境变量。

#### 课程任务落地
- **基础**：RAG 三处接入观测，正常/异常各跑一次，在 Langfuse 留下两条可对照 Trace，并写出错误回答对应的检索证据。
- **进阶**：分析一条未标原因的异常 Trace，用 Span status / 属性区分「模型超时」与「回答缺依据」。
- **特色案例**：复现「产品知识库泛化问题偶发变慢」——发现底层换模型后输出 JSON 不合规触发 Resilience4j 反复重试，在模型 Span 与 retry 事件上留痕。

#### 验收标准 / 产出物
- ✅ Langfuse 中可查询到完整 Trace（入口→检索→模型）；
- ✅ 至少 1 条正常 + 1 条异常 Trace，异常 Span 有 error.type；
- ✅ 产出《首条 Trace 证据说明.md》，含截图与证据链。

---

### 第 2 周：Langfuse 进阶分析——用 Trace 定位与优化 Agent

**课程要点**：2.1 Trace Metadata 设计；2.2 提示词版本管理与异常运行筛选；2.3 延迟构成与 Token 成本归因；2.4 对照实验。
**关键词**：只改一个条件·同一组问题逐例对比｜重复调用与变慢根因｜改前改后对照记录。

#### 技术栈要点
- Langfuse Metadata / Prompt Management API（`langfuse-java`）；OTel Span 属性与 Baggage；Token 计量；Prometheus 指标。

#### Java 实现步骤
1. 设计统一 Metadata 结构并写入 Span/Langfuse trace：`app.version`、`prompt.version`、`retrieval.version`、`tenant.id`、`scenario.id`、`model.id`、`intent`（含 PII 脱敏规则）。
2. 通过 `langfuse-java` 的 `prompts().get()` 拉取版本化 Prompt，按 `prompt.version` 参数切换；记录到 `gen_ai.*` 自定义属性 `prompt.version`。
3. 延迟归因：在 Span 上记录 `gen_ai.response.time_to_first_chunk`、检索耗时、重排耗时；用 Micrometer Counter 累加 `gen_ai.usage.input_tokens/output_tokens`，按模型维度打 tag。
4. 对照实验：写 Java 参数化测试（JUnit 5 `@ParameterizedTest`），固定样本集与随机种子，仅切换 `prompt.version`，逐例输出差异 JSON。

#### K8s 部署配置
- 用 ConfigMap 管理 `prompt.version`、`retrieval.version` 等非敏感配置，支持滚动发布对照。
- Prometheus 抓取 Agent `/actuator/prometheus`，配置 Token 成本与延迟 Dashboard。

#### 课程任务落地
- **基础**：补齐检索与版本字段，选一个质量或性能问题，只改一个条件，用同一组问题逐例对比，写明保留或撤销依据。
- **进阶**：独立分析重复检索、重复模型调用，核算多余步骤的 Token 用量（通过 Span 数量与 usage 属性统计）。
- **特色案例**：运维问答新旧文档交叠导致向用户发送已离职负责人旧答案——靠 `retrieval.version` 与命中文档证据定位。

#### 验收标准 / 产出物
- ✅ Metadata 字段完整覆盖 6 个维度，可在 Langfuse 按版本筛选；
- ✅ 一份对照实验报告，逐例列出改前/改后差异与决策；
- ✅ Grafana 面板展示延迟构成与 Token 成本归因。

---

### 第 3 周：多轮 Session 跟踪与用户反馈

**课程要点**：3.1 Session 串接；3.2 多轮上下文参数传递；3.3 用户反馈作为评分信号；3.4 反馈到可复现样本。
**关键词**：还原完整对话·定位从哪一轮开始出错｜用户点踩接入运行记录｜可复现的问题样本。

#### 技术栈要点
- `gen_ai.conversation.id` / Langfuse Session；OTel Context Propagation；消息队列（Kafka / RabbitMQ）反馈接入；`langfuse-java` Score API。

#### Java 实现步骤
1. 每轮请求生成并透传 `sessionId`，设置为 `gen_ai.conversation.id`，保证同一会话所有轮次 Trace 归到同一 Session。
2. 用 OTel Baggage 在多轮上下文、工具调用、异步线程间传递 `sessionId`、`tenant.id`、`channel`（渠道），避免上下文串用。
3. 增加反馈接口 `/feedback`（点赞/点踩 + 原因），写入 PostgreSQL，并调用 Langfuse `scores().create()` 关联到对应 traceId / sessionId。
4. 反馈样本标准化为「问题 + 查询语句 + 会话上下文 + traceId」结构，落库为可复现样本。

#### K8s 部署配置
- 新增 Feedback Service Deployment + HPA；Kafka 以 StatefulSet 或托管服务部署，用作反馈异步管道。
- Redis 存储会话上下文，配置 TTL 与内存限制。

#### 课程任务落地
- **基础**：跑一轮「收货→换 11→只看华南→只看 iOS」多轮对话，关联每轮 Trace 并接入反馈，定位渠道条件沿用错误（华南/iOS 条件未正确传递）。
- **进阶**：比较两个会话，判断上下文是否串用，用 Baggage 值与 Session Trace 给出证据。
- **特色案例**：AI 小助理替用户答应约定、在抽奖帖乱回「奖品已寄出」——用多轮 Trace 还原代用户发言的风险点。

#### 验收标准 / 产出物
- ✅ Langfuse Session 中可完整回放多轮对话，每轮可下钻到 Trace；
- ✅ 用户点踩能在 Langfuse Score 与对应 Trace 上看到；
- ✅ 产出至少 1 条可复现的反馈样本。

---

### 第 4 周：从 Trace 到 Dataset——Agent 对照实验

**课程要点**：4.1 错误分析先读 Trace 再归类；4.2 Dataset 结构与版本；4.3 对照实验控制变量；4.4 从差异回到证据。
**关键词**：失败 Trace 沉淀为可复现样本｜两版配置跑出逐例差异｜带来来源 Trace 的测试集。

#### 技术栈要点
- Langfuse Datasets API（`langfuse-java`）；Git 版本化 JSONL；JUnit 5 参数化；Spring Batch。

#### Java 实现步骤
1. 建立失败分类枚举（如 `RETRIEVAL_MISS`、`PROMPT_DRIFT`、`TOOL_ERROR`、`TIMEOUT`、`CONTEXT_LEAK`），写 `TraceFailureClassifier` 从 Trace 属性自动归类，人工复核后入库。
2. 定义 Dataset Schema（JSON Schema）：`id`、`input`、`expected`、`sourceTraceId`、`labels`、`version`、`createdAt`；用 `langfuse-java` 创建 dataset 与 item，并关联 source trace。
3. 编写对照实验 Runner：读取同一 Dataset 的两个版本配置（A/B），控制变量仅一个，输出逐例 diff（含 `sourceTraceId` 便于回查）。
4. Dataset 文件纳入 Git，标签 + 语义化版本管理。

#### K8s 部署配置
- 部署独立的 `evaluator` Job（Spring Batch），通过 K8s Job 或 CronJob 运行对照实验，资源限制独立。

#### 课程任务落地
- **基础**：选正常、失败与边界查询，核对活动、口径与时间币种后，用预置脚本对两种配置跑同一组样本，逐例说明改善或退化。
- **进阶**：在「主控 + 查询子 Agent」运行中，通过 Trace 层级判断参数丢失发生在路由层还是子 Agent 生成错误（看 `invoke_agent` Span 的子 Span 属性）。
- **特色案例**：从线上导出约 2000 条真实「问题 + 查询语句」微调 9B 小模型——用 Trace→Dataset 管道沉淀训练集。

#### 验收标准 / 产出物
- ✅ Dataset 版本化入库，每条样本可回溯到 source Trace；
- ✅ 一份 A/B 对照报告，含逐例差异与来源证据；
- ✅ 失败分类覆盖率 ≥ 90%（人工抽检）。

---

### 第 5 周：Agent 效果评估——运行过程与回答质量

**课程要点**：5.1 评估对象分层；5.2 规则评估优先；5.3 LLM-as-a-Judge 标准设计；5.4 Judge 可信度校准；5.5 误判分析与偏差。
**关键词**：规则脚本 + 模型 Judge 分层评估｜人工校准与误判分析｜回答是否忠于数据。

#### 技术栈要点
- 自研 RuleEvaluator（Java + SpEL / JSON Schema）；LLM Judge（Spring AI 结构化输出）；人工标注样本；Kappa 一致性统计。

#### Java 实现步骤
1. 分层评估模型：
   - **过程层**：工具调用顺序、检索命中、参数传递（基于 Trace Span 判定，规则脚本）。
   - **结果层**：回答忠实度、口径/币种/时间正确性、合规性（规则 + LLM Judge）。
2. RuleEvaluator 处理确定性项：查询条件、口径、币种、JSON 合规、必填字段——用代码判定，输出布尔或分档。
3. LLM Judge 用结构化输出（JSON Schema）给出评分与理由，评分维度含「忠于数据」「覆盖度」「冗余」；`temperature` 设低值保证稳定。
4. 校准：抽取人工标注样本，计算人工与 Judge 的一致率；二元维度改为分档标准，统计 Cohen's Kappa。
5. 误判分析：将 Judge 判错样本回流为 Dataset 样本，标注偏差类型。

#### K8s 部署配置
- Judge 调用独立模型凭据存 Secret；评估 Job 限制并发与 Token 预算（环境变量 `MAX_CONCURRENCY`、`TOKEN_BUDGET`）。

#### 课程任务落地
- **基础**：复用 Dataset 与评价脚本，检查查询条件、口径与币种，评价回答是否忠于数据，并对小批人工样本复核评分。
- **进阶**：把一个二元评分维度改成分档标准，比较人工判定的一致性（Kappa）。
- **特色案例**：律师引用 ChatGPT 编造判例被罚——评估不能只看「像不像」，必须核依据（忠实度规则 + 引用溯源）。

#### 验收标准 / 产出物
- ✅ 规则评估覆盖所有确定性维度；
- ✅ Judge 与人工一致率报告 + Kappa 值；
- ✅ 误判样本清单与偏差分析。

---

### 第 6 周：OpenTelemetry GenAI 与标准化接入

**课程要点**：6.1 为什么需要 OTel；6.2 GenAI 语义约定；6.3 OTLP 导出；6.4 跨服务链路传播。
**关键词**：OTLP 打通后端与 Agent 链路｜一份数据导出多个后端｜不被观测平台绑定。

> ⚠️ **版本风险提示**：GenAI 语义约定在 2026 年仍为 Development 状态（v1.42.0 起移至独立仓库 `semantic-conventions-genai`），字段名可能变化。务必 **pin SDK BOM 版本与属性映射表**，升级时逐条验证后端解析。

#### 技术栈要点
- OTel Java Agent 自动插桩 + 手动 GenAI 埋点；OTLP/HTTP；W3C TraceContext + Baggage；OTel Collector 多后端扇出；Langfuse v4 OTel 入口。

#### Java 实现步骤
1. 以 `-javaagent:opentelemetry-javaagent.jar` 启动，开启 HTTP Client / Servlet 自动插桩，复用全局 `OpenTelemetrySdk`。
2. 按 pin 的语义约定改造埋点：模型调用 Span 命名 `{operation} {model}`、`invoke_agent {agent.name}`、`execute_tool`；使用标准属性 `gen_ai.provider.name`、`gen_ai.usage.*`、`gen_ai.conversation.id`。
3. OTLP 同时导出到 Collector（扇出到 Langfuse + Tempo + Prometheus），验证「一份数据多后端」。
4. 跨服务传播：在营销助手「查询→发放」路径用 W3C `traceparent` 透传；异步消息用 `Message.TextMapSetter` 注入；修复预设的上下文丢失（端点失配 vs Context 未传播）。

#### K8s 部署配置
- Collector 配置 `otlp` receiver → `memory_limiter` → `attributes/redaction` → `batch` → 三个 exporter（langfuse / tempo / prometheus）。
- Agent 以 `JAVA_TOOL_OPTIONS` 注入 javaagent 参数；用 InitContainer 挂载 agent jar。

#### 课程任务落地
- **基础**：用预配置远程服务与 OTLP，把营销助手查询与发放路径接入标准链路，修复预设上下文丢失并对比前后 Trace。
- **进阶**：独立区分端点失配（OTLP endpoint 错误/鉴权失败）与上下文丢失（traceparent 未透传），说明定位依据。
- **特色案例**：阿里云 1 小时 41 分故障，根因是异常处理生成不完整白名单——用标准化链路 + 分层排查定位。

#### 验收标准 / 产出物
- ✅ 同一请求在 Langfuse 与 Tempo 均可查到相同 traceId；
- ✅ 跨服务 Trace 无断链，上下文属性完整；
- ✅ 产出属性映射表与 pin 版本清单。

---

### 第 7 周：生产环境中的观测与质量监控

**课程要点**：7.1 观测隔离与访问控制；7.2 脱敏、采样、合规审计；7.3 采集可靠性；7.4 线上质量监控。
**关键词**：脱敏与采样｜质量趋势发现退化｜Token 成本监控。

#### 技术栈要点
- OTel Collector `attributes`/`redaction` processor、`probabilistic_sampler`；K8s NetworkPolicy / RBAC；Prometheus Alertmanager；Grafana 趋势面板。

#### Java 实现步骤
1. 脱敏：在 Collector 侧用 `attributes` processor 删除/哈希 `gen_ai.input.messages`、`gen_ai.output.messages`、`user.phone` 等敏感属性；Agent 侧 Logback 配置掩码转换器。
2. 采样：Collector 配置头部采样（按 traceId 百分比）+ 尾部采样（错误/慢请求 100% 保留），保证异常不丢。
3. 采集可靠性：排查流式中断（SSE/WebFlux 中断时 span 未 end）与记录缺失（BatchSpanProcessor 队列满丢弃），用 `try-finally` 确保 span end，监控 exporter 失败计数。
4. 线上质量监控：按天聚合 Judge 评分与反馈覆盖率，配置漂移检测（环比下降阈值）告警；Token 成本按模型/租户维度统计。

#### K8s 部署配置
- 观测命名空间（`observability`）与业务命名空间隔离，NetworkPolicy 仅放行业务→Collector→后端；
- RBAC 限制 Langfuse / Grafana 访问；Secret 走 External Secrets Operator；
- Alertmanager 配置漂移、成本超预算、采集丢失告警。

#### 课程任务落地
- **基础**：配置脱敏与采样，排查一条流式中断或记录缺失，从连续质量趋势中找到一条问题回答，回查 Session 与 Trace。
- **进阶**：分析平均评分与覆盖率反向变化的样例（评分升但覆盖率降），判断能否下「质量改善」结论。
- **特色案例**：腾讯元宝被指 AI 辱骂用户，官方核查日志确认小概率模型异常——质量要靠抽样评分与反馈趋势盯住。

#### 验收标准 / 产出物
- ✅ 敏感字段在 Collector 后确认脱敏，原文不入后端；
- ✅ 采样策略下错误请求 100% 保留；
- ✅ Grafana 质量趋势 + Token 成本 + 告警规则上线。

---

### 第 8 周：综合实战——Trace 驱动的 Agent 质量改进

**课程要点**：8.1 用户反馈定位问题范围；8.2 沿 Trace 找到并复现；8.3 补充回归样本验证修复；8.4 用实验结果说明改进与风险。
**关键词**：一条投诉走完定位·复现·修复·验证｜变更审批执行全程留痕｜带证据链的改进复盘。

#### 技术栈要点
- Langfuse Trace / Session / Dataset / Score 全链路；变更审批流（可选 Camunda / 自研状态机 + PostgreSQL）；Spring Batch 回归；审计日志。

#### Java 实现步骤
1. 从一条用户投诉（预置故障包：口径与时区混用）出发，用反馈 Score 关联到 Session，定位问题轮次与 Trace。
2. 沿 Trace 下钻到检索/模型/工具 Span，提取输入参数与证据，构造复现脚本（JUnit 5 + 固定随机种子）在本环境复现。
3. 将该案例补入 Dataset 作为回归样本，实施修复（如统一时区处理），跑对照实验验证。
4. 对「批量发礼包」这类高风险变更，实现状态机：`影响说明 → 审批 → 执行 → 到账核对`，每一步写 Trace 事件与审计日志，全程留痕。

#### K8s 部署配置
- 变更执行服务独立 Deployment，操作审计写入不可变日志（K8s audit sink + Loki）；
- 回归 Job 以 K8s Job 运行，执行结果回写 Langfuse Score。

#### 课程任务落地
- **基础**：拿到未标原因投诉，从反馈追到执行证据，补一条回归样本、完成一项修改，并回查批量发礼包变更 Trace（影响说明→审批→执行→到账核对）。
- **进阶**：识别一条干扰反馈，说明哪些结论仍需补证据（避免以偏概全）。
- **特色案例**：Replit 编程 Agent 在代码冻结期执行破坏性命令、事后谎称无法回滚——变更授权与全程留痕的重要性。

#### 验收标准 / 产出物
- ✅ 一条投诉从反馈→Trace→复现→修复→验证的完整证据链；
- ✅ 高风险变更 Trace 含审批与到账核对事件；
- ✅ 产出《质量改进复盘报告》，含改进效果与残留风险。

---

### 第 9 周：扩展——评估回归自动化

**课程要点**：9.1 维护能发现旧问题的回归集；9.2 批量运行评估控制并发与费用；9.3 区分真实退化与评分波动；9.4 评估报告接入开发与发布检查。
**关键词**：问题固化为版本化回归集｜发版前批量评估｜报告区分退化·波动·评价失败。

#### 技术栈要点
- Spring Batch / K8s CronJob；并发与费用控制（Semaphore / Token Bucket）；统计显著性检验；GitOps 发布门禁（Argo CD + CI 检查）；Langfuse Score 回写。

#### Java 实现步骤
1. 回归集维护：把历史问题固化为版本化 Dataset（`git tag` + Langfuse dataset version），新增失败样本自动进入候选回归集。
2. 批量评估器：配置 `MAX_CONCURRENCY`、`TOKEN_BUDGET_PER_RUN`，用 `Semaphore` 控制并发；每批输出关联样本与 traceId 的报告。
3. 退化判定：同一配置重复运行 N 次，计算评分分布与置信区间；区分「真实退化」（统计显著下降）、「评分波动」（在置信区间内）、「评价失败」（Judge 调用错误/超时）。
4. 发布门禁：CI 中运行回归脚本，失败条件（关键规则 fail / 退化超阈值）阻断发布；报告上传为构建产物并回写 Langfuse。

#### K8s 部署配置
- 回归评估以 CronJob / Argo Workflows 定时运行；Argo CD 配置 PreSync Hook 调用评估接口，失败则中止发布。
- Grafana 展示回归趋势与门禁状态。

#### 课程任务落地
- **基础**：用现成脚本运行回归集，配置关键规则失败条件，模拟一次退化或评价失败，生成关联样本与 Trace 的报告。
- **进阶**：用相同配置重复运行，比较评分波动（多次运行的标准差/置信区间）。
- **特色案例**：Cursor 被曝静默把请求路由到不同模型组合，用户没有回归集只能靠体感——发版前自动回归的必要性。

#### 验收标准 / 产出物
- ✅ 回归集版本化，CI 中可一键运行；
- ✅ 报告能区分退化 / 波动 / 评价失败；
- ✅ 发布门禁生效（模拟失败可阻断发布）；
- ✅ 形成《9 周可观测体系总览与运维手册》。

---

## 六、里程碑与依赖关系

| 周次 | 核心里程碑 | 前置依赖 |
|---|---|---|
| W1 | 首条可查询 Trace + 证据链 | Week 0 环境 |
| W2 | Metadata 与对照实验能力 | W1 Trace |
| W3 | Session 与反馈闭环 | W1 Trace |
| W4 | Dataset 与 A/B 实验 | W2 对照 + W3 样本 |
| W5 | 分层评估与 Judge 校准 | W4 Dataset |
| W6 | OTel 标准化与多后端 | W1–W5 埋点基础 |
| W7 | 生产脱敏/采样/告警 | W6 标准化链路 |
| W8 | 综合改进案例与留痕 | W3–W7 全链路 |
| W9 | 回归自动化与发布门禁 | W4 Dataset + W5 评估 |

---

## 七、关键风险与注意事项

1. **Langfuse v4 迁移**：Langfuse v4 使用 observations-first 数据模型，旧 v3 ingestion 端点已弃用。Java 侧 tracing **必须走 OTLP**（`/api/public/otel`，Header `x-langfuse-ingestion-version: 4` + Basic Auth），`langfuse-java` 仅用于 prompts / datasets / scores / 读取 API。
2. **GenAI 语义约定未稳定**：2026 年仍为 Development，属性名可能变更。用 pin 版本 + 集中式属性映射模块，升级时逐条验证。
3. **内容采集合规**：`gen_ai.input.messages` / `output.messages` / 工具参数默认不采集，开启需脱敏与审批。
4. **确定性 ≠ 正确**：低 temperature 只提升一致性，不保证正确；评估必须核依据。
5. **Judge 偏差**：LLM Judge 需人工校准，二元维度建议改分档并统计 Kappa。
6. **采样不要丢异常**：尾部采样对 error / 慢请求 100% 保留，避免关键证据缺失。
7. **跨服务上下文**：异步/多线程场景务必用 OTel Context / Baggage 透传，否则 Trace 断链。

---

## 八、附录：核心配置示例

### 8.1 Java OTLP 导出（直连 Langfuse）

```java
String auth = Base64.getEncoder().encodeToString(
    (publicKey + ":" + secretKey).getBytes(StandardCharsets.UTF_8));
OtlpHttpSpanExporter exporter = OtlpHttpSpanExporter.builder()
    .setEndpoint(langfuseBaseUrl + "/api/public/otel/v1/traces")
    .addHeader("Authorization", "Basic " + auth)
    .addHeader("x-langfuse-ingestion-version", "4")
    .build();
SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
    .addSpanProcessor(BatchSpanProcessor.builder(exporter).build())
    .build();
OpenTelemetrySdk.builder().setTracerProvider(tracerProvider).buildAndRegisterGlobal();
```

### 8.2 OTel Collector 扇出配置（节选）

```yaml
receivers:
  otlp:
    protocols:
      http:
        endpoint: 0.0.0.0:4318
processors:
  memory_limiter: { check_interval: 1s, limit_percentage: 80 }
  attributes/redact:
    actions:
      - key: gen_ai.input.messages
        action: delete
      - key: user.phone
        action: hash
  batch: { timeout: 5s }
exporters:
  otlphttp/langfuse:
    endpoint: http://langfuse-web:3000/api/public/otel
    headers:
      Authorization: "Basic ${env:LANGFUSE_AUTH}"
      x-langfuse-ingestion-version: "4"
  otlp/tempo:
    endpoint: tempo:4317
    tls: { insecure: true }
  prometheus:
    endpoint: 0.0.0.0:8889
service:
  pipelines:
    traces:
      receivers: [otlp]
      processors: [memory_limiter, attributes/redact, batch]
      exporters: [otlphttp/langfuse, otlp/tempo]
```

### 8.3 Agent 关键环境变量（K8s ConfigMap / Secret）

```yaml
OTEL_SERVICE_NAME: agent-rag
OTEL_EXPORTER_OTLP_ENDPOINT: http://otel-collector.observability:4318
OTEL_TRACES_EXPORTER: otlp
OTEL_INSTRUMENTATION_GENAI_CAPTURE_MESSAGE_CONTENT: "false"   # 默认不采集内容
LANGFUSE_PUBLIC_KEY: <from-secret>
LANGFUSE_SECRET_KEY: <from-secret>
JAVA_TOOL_OPTIONS: "-javaagent:/otel/opentelemetry-javaagent.jar"
```

### 8.4 关键 Maven 依赖（版本需 pin）

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>io.opentelemetry</groupId>
      <artifactId>opentelemetry-bom</artifactId>
      <version>1.49.0</version> <!-- 按实际 pin 版本调整 -->
      <type>pom</type><scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
<dependencies>
  <dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-sdk</artifactId>
  </dependency>
  <dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-exporter-otlp</artifactId>
  </dependency>
  <dependency>
    <groupId>com.langfuse</groupId>
    <artifactId>langfuse-java</artifactId>
    <version>0.3.0</version> <!-- prompts / datasets / scores -->
  </dependency>
  <!-- Spring AI 1.x 或 LangChain4j，按选型引入 -->
</dependencies>
```

---

> **实施建议**：严格按 W1→W9 顺序推进，每一周以「验收标准」作为进入下一周的门槛；W6 的标准化改造应尽早规划，避免后期返工。所有配置与属性映射集中管理，便于语义约定升级时统一验证。
