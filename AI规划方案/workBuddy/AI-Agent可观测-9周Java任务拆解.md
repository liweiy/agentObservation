# AI Agent 可观测性：9 周 Java 开发任务拆解

> 每个任务对应课程一周，聚焦 **Java 编码落地**（Spring Boot 3.3 + Spring AI / LangChain4j + OpenTelemetry Java SDK + Langfuse）。
> K8s 部署、Collector 配置见配套文档《AI-Agent可观测-9周实现计划.md》。每个任务均给出**具体步骤、类名/方法、关键代码、自测验收**，可直接排期到人日。

---

## 通用前置约定（9 个任务共用，先建好）

### 0.1 包结构

```
com.example.agentobs
├── common/            # 常量、上下文、工具类
├── config/            # OTel / Langfuse / 评估配置
├── trace/             # 埋点、Span 管理
├── session/           # Session 与上下文传播
├── feedback/          # 反馈接入
├── dataset/           # 数据集与失败分类
├── eval/              # 规则评估 + LLM Judge
├── standardization/   # GenAI 语义约定映射
├── governance/        # 脱敏、采样、可靠性
├── audit/             # 变更状态机与审计
└── regression/        # 回归执行与发布门禁
```

### 0.2 Maven 依赖（版本 pin）

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>io.opentelemetry</groupId>
      <artifactId>opentelemetry-bom</artifactId>
      <version>1.49.0</version>
      <type>pom</type><scope>import</scope>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-dependencies</artifactId>
      <version>3.3.4</version>
      <type>pom</type><scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
  <dependency><groupId>io.micrometer</groupId><artifactId>micrometer-registry-prometheus</artifactId></dependency>
  <dependency><groupId>io.opentelemetry</groupId><artifactId>opentelemetry-sdk</artifactId></dependency>
  <dependency><groupId>io.opentelemetry</groupId><artifactId>opentelemetry-exporter-otlp</artifactId></dependency>
  <dependency><groupId>io.opentelemetry</groupId><artifactId>opentelemetry-context</artifactId></dependency>
  <dependency><groupId>com.langfuse</groupId><artifactId>langfuse-java</artifactId><version>0.3.0</version></dependency>
  <dependency><groupId>io.github.resilience4j</groupId><artifactId>resilience4j-spring-boot3</artifactId></dependency>
  <dependency><groupId>org.springframework.batch</groupId><artifactId>spring-boot-starter-batch</artifactId></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
  <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  <!-- Spring AI 1.x 或 LangChain4j，二选一，按团队选型引入 -->
</dependencies>
```

### 0.3 全局配置类（先建骨架）

```java
@Configuration
public class ObservabilityProperties {
    @Value("${otel.exporter.endpoint:http://otel-collector:4318}")
    private String otlpEndpoint;
    @Value("${langfuse.host}")     private String langfuseHost;
    @Value("${langfuse.public-key}") private String publicKey;
    @Value("${langfuse.secret-key}") private String secretKey;
    @Value("${trace.capture-content:false}") private boolean captureContent;
    // getter 略
}
```

---

## 任务 1（第 1 周）：首条 Trace 与证据追溯

**目标**：在 RAG 链路的入口 / 检索 / 模型调用三处埋点，产出可查询、有证据的正常与异常 Trace。

### 步骤 1.1 定义属性常量
新建 `common/TraceAttrs.java`，集中管理属性名（避免散落字符串，便于 W6 标准化改造）：

```java
public final class TraceAttrs {
    public static final String AGENT_NAME      = "gen_ai.agent.name";
    public static final String OPERATION       = "gen_ai.operation.name";
    public static final String CONVERSATION_ID = "gen_ai.conversation.id";
    public static final String REQUEST_MODEL   = "gen_ai.request.model";
    public static final String USAGE_INPUT     = "gen_ai.usage.input_tokens";
    public static final String USAGE_OUTPUT    = "gen_ai.usage.output_tokens";
    public static final String RETRIEVAL_HITS  = "app.retrieval.hits";   // 业务自定义
    public static final String RETRIEVAL_MS    = "app.retrieval.duration_ms";
    private TraceAttrs() {}
}
```

### 步骤 1.2 初始化 OTel SDK
新建 `config/OpenTelemetryConfig.java`，注册全局 SDK（**必须在任何埋点类被加载前执行**）：

```java
@Configuration
public class OpenTelemetryConfig {
    @Bean(destroyMethod = "shutdown")
    public SdkTracerProvider tracerProvider(ObservabilityProperties p) {
        String auth = Base64.getEncoder().encodeToString(
            (p.getPublicKey() + ":" + p.getSecretKey()).getBytes(UTF_8));
        OtlpHttpSpanExporter exporter = OtlpHttpSpanExporter.builder()
            .setEndpoint(p.getLangfuseHost() + "/api/public/otel/v1/traces")
            .addHeader("Authorization", "Basic " + auth)
            .addHeader("x-langfuse-ingestion-version", "4")
            .build();
        SdkTracerProvider provider = SdkTracerProvider.builder()
            .addSpanProcessor(BatchSpanProcessor.builder(exporter).build())
            .setResource(Resource.getDefault().merge(
                Resource.builder().put("service.name", "agent-rag").build()))
            .build();
        OpenTelemetrySdk.builder().setTracerProvider(provider).buildAndRegisterGlobal();
        return provider;
    }
    @Bean
    public Tracer tracer() {
        return GlobalOpenTelemetry.get().getTracer("com.example.agentobs");
    }
}
```

### 步骤 1.3 建立 Span 作用域工具
新建 `trace/TraceScope.java`，用 `try-with-resources` 保证 Span 一定 end：

```java
public final class TraceScope implements AutoCloseable {
    private final Span span;
    private final Scope scope;
    public TraceScope(Tracer tracer, String name, Span parent) {
        SpanBuilder b = tracer.spanBuilder(name);
        if (parent != null) b.setParent(Context.current().with(parent));
        this.span = b.startSpan();
        this.scope = span.makeCurrent();
    }
    public Span span() { return span; }
    public static void fail(Span span, Throwable t) {
        span.setStatus(StatusCode.ERROR, t.getMessage());
        span.recordException(t);
    }
    @Override public void close() { scope.close(); span.end(); }
}
```

### 步骤 1.4 入口埋点
新建 `trace/ChatTraceService.java`，包裹整条 RAG 链路：

```java
public Answer chat(String question, String sessionId) {
    try (TraceScope root = new TraceScope(tracer, "invoke_agent rag-agent", null)) {
        root.span().setAttribute(TraceAttrs.AGENT_NAME, "rag-agent");
        root.span().setAttribute(TraceAttrs.CONVERSATION_ID, sessionId);
        root.span().setAttribute("app.question", digest(question)); // 默认只记摘要
        try {
            List<Doc> docs = retriever.search(question, root.span());
            Answer answer = modelClient.generate(question, docs, root.span());
            root.span().setAttribute(TraceAttrs.RETRIEVAL_HITS, docs.size());
            return answer;
        } catch (RuntimeException e) {
            TraceScope.fail(root.span(), e);
            throw e;
        }
    }
}
```

### 步骤 1.5 检索埋点
在 `Retriever.search(question, parentSpan)` 内用子 Span 记录耗时与命中：

```java
try (TraceScope s = new TraceScope(tracer, "execute_tool vector_search", parent)) {
    long t0 = System.nanoTime();
    List<Doc> docs = vectorStore.similaritySearch(question, topK);
    s.span().setAttribute("gen_ai.tool.name", "vector_search");
    s.span().setAttribute(TraceAttrs.RETRIEVAL_MS, (System.nanoTime()-t0)/1_000_000);
    s.span().setAttribute("app.retrieval.doc_ids",
        docs.stream().map(Doc::id).collect(joining(",")));
    return docs;
}
```

### 步骤 1.6 模型调用埋点
在 `ModelClient.generate(...)` 内记录模型、Token、异常：

```java
try (TraceScope s = new TraceScope(tracer, "chat " + modelName, parent)) {
    s.span().setAttribute(TraceAttrs.OPERATION, "chat");
    s.span().setAttribute(TraceAttrs.REQUEST_MODEL, modelName);
    ChatResponse r = chatModel.call(prompt);
    s.span().setAttribute(TraceAttrs.USAGE_INPUT,  r.getMetadata().getUsage().getPromptTokens());
    s.span().setAttribute(TraceAttrs.USAGE_OUTPUT, r.getMetadata().getUsage().getGenerationTokens());
    if (p.captureContent()) s.span().setAttribute("gen_ai.output.messages", sanitize(r.getResult()));
    return toAnswer(r);
}
```

### 步骤 1.7 自测验收
- 写 `ChatTraceServiceTest`：正常用例 + 超时用例（用 Mockito 抛 `TimeoutException`）。
- 用 `InMemorySpanExporter` 断言 Span 数量=3、父子关系正确、异常 Span 有 `error.type`。
- 人工在 Langfuse UI 确认两条 Trace 可查、异常回答能下钻到检索文档 id。

**交付物**：`TraceAttrs`、`OpenTelemetryConfig`、`TraceScope`、`ChatTraceService`、`Retriever`/`ModelClient` 改造、`ChatTraceServiceTest`。

---

## 任务 2（第 2 周）：Metadata 设计与对照实验

**目标**：Trace 携带版本化 Metadata，可按 Prompt / 检索版本筛选；能跑"只改一个变量"的逐例对照。

### 步骤 2.1 定义 Metadata 模型
新建 `common/TraceMetadata.java`（record）：

```java
public record TraceMetadata(
    String appVersion, String promptVersion, String retrievalVersion,
    String tenantId, String scenarioId, String modelId, String intent) {}
```

### 步骤 2.2 Metadata 注入器
新建 `trace/MetadataEnricher.java`，把字段写到根 Span 与 Langfuse trace：

```java
public void apply(Span span, TraceMetadata m) {
    span.setAttribute("app.version", m.appVersion());
    span.setAttribute("app.prompt.version", m.promptVersion());
    span.setAttribute("app.retrieval.version", m.retrievalVersion());
    span.setAttribute("app.tenant.id", hash(m.tenantId()));
    span.setAttribute("app.scenario.id", m.scenarioId());
    span.setAttribute(TraceAttrs.REQUEST_MODEL, m.modelId());
}
```

### 步骤 2.3 Prompt 版本管理
新建 `config/PromptVersionManager.java`，用 `langfuse-java` 拉取版本化 Prompt：

```java
LangfuseClient client = LangfuseClient.builder()
    .url(p.getLangfuseHost()).credentials(p.getPublicKey(), p.getSecretKey()).build();
String prompt = client.prompts().get(GetPromptRequest.builder()
    .promptName("rag-answer").version(Integer.valueOf(version)).build()).getPrompt();
```
- 定义常量 `PROMPT_V1` / `PROMPT_V2`，非版本字段从 ConfigMap 注入。

### 步骤 2.4 延迟与 Token 归因
新建 `trace/LatencyRecorder.java`、`trace/TokenUsageRecorder.java`：
- `LatencyRecorder.record(spanName, durationMs)`：按 Span 名打点 Micrometer `Timer`。
- `TokenUsageRecorder.record(modelId, in, out)`：`Counter` 按 `model` tag 累加，Grafana 据此做成本归因。

### 步骤 2.5 对照实验 Runner
新建 `eval/ABExperimentRunner.java`，JUnit 5 参数化 + 固定种子：

```java
@ParameterizedTest
@MethodSource("cases")
void compare(Case c) {
    Answer a = run(c, "v1");   // 仅 promptVersion 不同
    Answer b = run(c, "v2");
    report.add(Diff.of(c.id(), a, b, a.traceId(), b.traceId()));
}
```
- 输出 `ab-result.json`：逐例 `{caseId, v1Answer, v2Answer, v1TraceId, v2TraceId, verdict}`。

### 步骤 2.6 自测验收
- 断言：变更 Prompt 版本时 `app.prompt.version` 在 Trace 中可见；未变更字段值一致。
- 产出对照报告，写明保留/撤销结论及依据（附 traceId）。

**交付物**：`TraceMetadata`、`MetadataEnricher`、`PromptVersionManager`、`LatencyRecorder`、`TokenUsageRecorder`、`ABExperimentRunner` + 报告。

---

## 任务 3（第 3 周）：多轮 Session 跟踪与反馈评分

**目标**：多轮对话归属同一 Session，用户反馈（点踩）写入 Trace 评分并可复现。

### 步骤 3.1 Session 上下文
新建 `session/SessionContext.java`：用 `ThreadLocal<String>` + `TransmittableThreadLocal` 保存 `sessionId`，并在入口拦截器初始化：

```java
@Component
public class SessionInterceptor implements HandlerInterceptor {
    public boolean preHandle(req, resp, handler) {
        String sid = firstNonBlank(req.getHeader("X-Session-Id"), UUID.randomUUID().toString());
        SessionContext.set(sid); return true;
    }
    public void afterCompletion(...) { SessionContext.clear(); }
}
```
- 入口 Span 的 `gen_ai.conversation.id` 从 `SessionContext.get()` 取。

### 步骤 3.2 跨线程/异步 Baggage 透传
新建 `session/BaggagePropagator.java`：

```java
Baggage baggage = Baggage.current().toBuilder()
    .put("app.session.id", sid).put("app.tenant.id", tenant).build();
try (Scope s = baggage.makeCurrent()) {
    // 下游模型调用、异步任务在此 Scope 内执行
}
```
- 异步线程用 `TtlExecutors` 包装线程池，确保 Baggage 传递。

### 步骤 3.3 反馈接入
新建 `feedback/FeedbackController.java` 与 `FeedbackService.java`：

```java
@PostMapping("/feedback")
public void feedback(@RequestBody Feedback f) {
    repo.save(f);                                    // PostgreSQL 落库
    langfuse.scores().create(CreateScoreRequest.builder()
        .traceId(f.traceId()).name("user_feedback")
        .value(f.thumbUp() ? 1.0 : 0.0)
        .comment(f.reason()).build());
}
```
- 数据库表 `feedback(id, session_id, trace_id, thumb_up, reason, created_at)`。

### 步骤 3.4 反馈转可复现样本
新建 `feedback/FeedbackSampleMapper.java`：把 `{sessionId, traceId, 当轮问题, 上下文快照}` 组装为样本，落 `reproducible_sample` 表。

### 步骤 3.5 自测验收
- 跑多轮对话「收货→换11→只看华南→只看 iOS」，断言 4 轮 Trace 的 `gen_ai.conversation.id` 相同。
- 断言点踩后 Langfuse 对应 traceId 出现 `user_feedback=0` Score。
- 产出一份渠道条件沿用错误的定位说明（附 Session 回放链接）。

**交付物**：`SessionContext`、`SessionInterceptor`、`BaggagePropagator`、`FeedbackController/Service`、`FeedbackSampleMapper` + 表结构。

---

## 任务 4（第 4 周）：Trace→Dataset 与 A/B 实验

**目标**：失败 Trace 归类沉淀为版本化 Dataset，支持同一数据集两版配置逐例对照。

### 步骤 4.1 失败分类
新建 `dataset/FailureCategory.java`（枚举）与 `TraceFailureClassifier.java`：

```java
public enum FailureCategory {
    RETRIEVAL_MISS, PROMPT_DRIFT, TOOL_ERROR, TIMEOUT, CONTEXT_LEAK, UNKNOWN
}
// 分类器读 Trace 属性：无命中→RETRIEVAL_MISS；error.type=TimeoutException→TIMEOUT；
// conversation.id 缺失但存在多轮→CONTEXT_LEAK ...
```

### 步骤 4.2 Dataset Schema
新建 `dataset/DatasetItem.java`（record）+ `dataset-schema.json`（JSON Schema 校验）：

```java
public record DatasetItem(String id, String input, String expected,
    String sourceTraceId, List<String> labels, String version) {}
```
- 必填校验：`sourceTraceId` 不为空（保证可回溯）。

### 步骤 4.3 Langfuse Dataset 同步
新建 `dataset/LangfuseDatasetSync.java`，用 `langfuse-java`：

```java
client.datasets().createItem(CreateDatasetItemRequest.builder()
    .datasetName("rag-regression").input(item.input())
    .expectedOutput(item.expected())
    .sourceTraceId(item.sourceTraceId()).build());
```

### 步骤 4.4 版本管理
新建 `dataset/DatasetVersionManager.java`：Dataset 以 JSONL 存 Git，`git tag dataset/v1.0`；同时写 Langfuse dataset version。提供 `load(version)` 与 `diff(v1,v2)`。

### 步骤 4.5 A/B 对照 Runner
新建 `dataset/ABExperimentRunner.java`（Spring Batch Job）：
- Reader 读 Dataset；Processor 分别调用配置 A/B（仅一个变量不同）；Writer 输出逐例 diff CSV。
- 每行记录 `sourceTraceId` 与两次运行的 traceId，支持回查。

### 步骤 4.6 自测验收
- 断言：每条样本能从 Dataset → Langfuse item → source Trace 三级回溯。
- 产出 A/B 报告，逐例标注改善/退化/不变。

**交付物**：`FailureCategory`、`TraceFailureClassifier`、`DatasetItem` + schema、`LangfuseDatasetSync`、`DatasetVersionManager`、`ABExperimentRunner`。

---

## 任务 5（第 5 周）：分层评估（规则 + LLM Judge）

**目标**：确定性项用 Java 规则判定，模糊项用 LLM Judge，并做人工校准。

### 步骤 5.1 评估模型
新建 `eval/EvaluationResult.java`：

```java
public record EvaluationResult(String sampleId, String dimension,
    double score, String verdict, String reason, String judgeModel, String traceId) {}
```

### 步骤 5.2 规则评估器
新建 `eval/RuleEvaluator.java`，用 SpEL + JSON Schema：

```java
public EvaluationResult evaluate(DatasetItem item, Answer answer) {
    // 规则：查询条件完整性 / 口径一致 / 币种一致 / 时间范围 / JSON 合规
    List<Violation> v = new ArrayList<>();
    if (!currencyMatches(item.expected(), answer)) v.add(Violation.CURRENCY);
    if (!jsonSchemaValid(answer.text())) v.add(Violation.JSON_INVALID);
    return v.isEmpty() ? pass() : fail(v);
}
```

### 步骤 5.3 LLM Judge
新建 `eval/LlmJudge.java`：结构化输出（JSON Schema），维度含 `faithfulness`/`coverage`/`redundancy`：

```java
String prompt = """
  依据给定证据判断回答是否忠于数据。输出 JSON：
  {"faithfulness": 0-4, "reason": "..."}
  证据：%s
  回答：%s
  """.formatted(evidence, answer);
JudgeOutput out = judgeModel.call(prompt, JudgeOutput.class); // temperature 设 0
```

### 步骤 5.4 可信度校准
新建 `eval/JudgeCalibrator.java`：
- 读人工标注样本，计算一致率与 Cohen's Kappa。
- 二元维度改 5 档，重新统计 Kappa；输出校准报告。

### 步骤 5.5 误判分析
新建 `eval/MismatchAnalyzer.java`：Judge 与人工不一致的样本回流 Dataset，标注偏差类型（`OVER_GENEROUS`/`STRICT`/`HALLUCINATION_BLIND`）。

### 步骤 5.6 自测验收
- 规则评估覆盖全部确定性维度，单测覆盖率 ≥ 80%。
- 输出 Judge 一致率与 Kappa 报告，二元→分档后 Kappa 提升有数据支撑。

**交付物**：`EvaluationResult`、`RuleEvaluator`、`LlmJudge`、`JudgeCalibrator`、`MismatchAnalyzer` + 校准报告。

---

## 任务 6（第 6 周）：OpenTelemetry GenAI 标准化接入

**目标**：埋点改用 `gen_ai.*` 标准属性；一份数据经 OTLP 扇出多后端；跨服务 Trace 不断链。

> 风险：GenAI 语义约定 2026 仍为 Development，必须 pin 版本并集中映射。

### 步骤 6.1 属性映射层
新建 `standardization/GenAiAttributes.java`，把自定义属性统一映射为标准名：

```java
public final class GenAiAttributes {
    public static void applyModelSpan(Span s, ModelCall call) {
        s.setAttribute("gen_ai.operation.name", "chat");
        s.setAttribute("gen_ai.provider.name", call.provider());
        s.setAttribute("gen_ai.request.model", call.requestModel());
        s.setAttribute("gen_ai.response.model", call.responseModel());
        s.setAttribute("gen_ai.usage.input_tokens", call.inTokens());
        s.setAttribute("gen_ai.usage.output_tokens", call.outTokens());
    }
    public static void applyAgentSpan(Span s, AgentRun run) {
        s.setAttribute("gen_ai.operation.name", "invoke_agent");
        s.setAttribute("gen_ai.agent.name", run.agentName());
        s.setAttribute("gen_ai.conversation.id", run.sessionId());
    }
}
```
- 任务 1–5 的 `TraceAttrs` 常量统一改为调用此类，**保留旧属性一份做兼容**（过渡期双写，W6 末移除）。

### 步骤 6.2 Java Agent 自动插桩
启动参数注入（不侵入代码）：

```
JAVA_TOOL_OPTIONS=-javaagent:/otel/opentelemetry-javaagent.jar \
  -Dotel.instrumentation.common.default-enabled=true \
  -Dotel.exporter.otlp.endpoint=http://otel-collector:4318
```

### 步骤 6.3 多后端扇出
SDK  exporter 指向 Collector 而非直连 Langfuse；Collector 配置三个 exporter（Langfuse / Tempo / Prometheus）。Java 侧只需确认 `OTEL_EXPORTER_OTLP_ENDPOINT` 指向 Collector。

### 步骤 6.4 跨服务传播
新建 `standardization/TraceContextPropagator.java`：

```java
// 出站 HTTP：
TextMapSetter<HttpURLConnection> setter = (c, k, v) -> c.setRequestProperty(k, v);
OpenTelemetry.getPropagators().getTextMapPropagator().inject(Context.current(), conn, setter);

// 出站消息（Kafka）：
TextMapSetter<ProducerRecord<String,String>> msetter =
    (r, k, v) -> r.headers().add(k, v.getBytes(UTF_8));
```
- 入站用 `extract` 恢复 Context，作为根 Span 的 parent。

### 步骤 6.5 自测验收
- 同一请求在 Langfuse 与 Tempo 查到相同 traceId。
- 构造「营销助手查询→发放」跨服务调用，断言 Trace 无断链，`traceparent` 透传正确。
- 产出 pin 版本清单与属性映射表。

**交付物**：`GenAiAttributes`、`TraceContextPropagator`、SDK 配置改造、属性映射表 + 多后端验证报告。

---

## 任务 7（第 7 周）：生产治理（脱敏 / 采样 / 可靠性 / 告警）

**目标**：Java 侧完成敏感信息兜底脱敏、采样策略标注、流式可靠性保障与质量趋势指标。

### 步骤 7.1 内容采集开关
在 `ObservabilityProperties` 中 `captureContent` 默认 `false`；仅当 K8s Secret 注入 `true` 且经过审批才开启 `gen_ai.input.messages` / `output.messages`。

### 步骤 7.2 Java 侧脱敏兜底
新建 `governance/Redactor.java`：

```java
public String sanitize(String text) {
    return text.replaceAll("1[3-9]\\d{9}", "***")            // 手机号
               .replaceAll("\\d{17}[\\dXx]", "***")          // 身份证
               .replaceAll("(?i)(password|token)=\\S+", "$1=***");
}
```
- Collector 侧仍做 `attributes/redact` 删除，Java 侧为纵深防御。

### 步骤 7.3 采样标注
新建 `governance/SamplingPolicy.java`：对 error 或慢请求（>2s）打 `app.sample.keep=true`，Collector 尾部采样据此 100% 保留：

```java
if (StatusCode.ERROR.equals(span.getStatus().getStatusCode()) || durationMs > 2000) {
    span.setAttribute("app.sample.keep", true);
}
```

### 步骤 7.4 流式可靠性
新建 `governance/StreamingSpanGuard.java`（WebFlux/SSE）：
- 用 `try-finally` + `doFinally` 保证 `span.end()` 在 `onComplete`/`onError`/`cancel` 时都执行。
- 记录 `app.stream.interrupted=true` 供排查。

### 步骤 7.5 Exporter 健康探针
新建 `governance/ExporterHealthIndicator.java`：统计 `BatchSpanProcessor` 丢弃数，暴露 `/actuator/health`，丢弃超阈值时标记 DOWN 触发告警。

### 步骤 7.6 质量趋势指标
新建 `governance/QualityMetrics.java`：Micrometer `Gauge`/`Counter` 记录日均 Judge 评分、反馈覆盖率、Token 成本，Grafana 配置环比下降告警。

### 步骤 7.7 自测验收
- 断言脱敏后 Trace 无明文手机号/身份证。
- 模拟 SSE 中断，断言 Span 仍正确 end、无丢失。
- 断言错误请求在采样后 100% 保留。

**交付物**：`Redactor`、`SamplingPolicy`、`StreamingSpanGuard`、`ExporterHealthIndicator`、`QualityMetrics`。

---

## 任务 8（第 8 周）：综合实战——投诉驱动的改进闭环

**目标**：从用户投诉出发，用 Trace 定位→复现→修复→验证，并对高风险变更全程留痕。

### 步骤 8.1 投诉定位
新建 `audit/ComplaintTraceFinder.java`：
- 输入投诉（含用户/时间/关键词），查 `feedback` 表 → 关联 `session_id` → 拉 Langfuse Session → 定位问题轮次 traceId。

### 步骤 8.2 证据抽取与复现
新建 `audit/TraceEvidenceExtractor.java`：从指定 Trace 抽取检索 docIds、模型版本、输入参数、时区/口径字段。
新建 `ReproduceScript`（JUnit 5）：固定随机种子与时钟，回放该请求并断言复现失败（预置故障：口径与时区混用）。

### 步骤 8.3 补回归样本 + 修复
- 调用任务 4 的 `LangfuseDatasetSync` 把该样本加入回归集。
- 修复时区处理（`ZoneId` 统一 UTC 存储 + 展示层转换），重跑复现脚本断言通过。

### 步骤 8.4 变更状态机与审计
新建 `audit/ChangeStateMachine.java`（状态枚举 + 转换校验）：

```java
public enum ChangeState { IMPACT_REVIEW, APPROVED, EXECUTING, RECONCILED, REJECTED }
// 转换规则：IMPACT_REVIEW -> APPROVED -> EXECUTING -> RECONCILED
// 非法转换抛 IllegalStateException；
```
- 每次状态转换写 Trace 事件 `span.addEvent("change.state", attrs)` + 审计表 `audit_log(change_id, from, to, operator, ts, trace_id)`。
- 以「批量发礼包」为例，覆盖 影响说明→审批→执行→到账核对。

### 步骤 8.5 自测验收
- 一条投诉具备完整证据链：反馈 Score → Session → Trace → 复现脚本 → 修复 → 回归通过。
- 高风险变更 Trace 含 `change.state` 事件，且非法转换被拒绝。
- 产出《质量改进复盘报告》。

**交付物**：`ComplaintTraceFinder`、`TraceEvidenceExtractor`、`ReproduceScript`、`ChangeStateMachine`、`audit_log` 表 + 复盘报告。

---

## 任务 9（第 9 周）：评估回归自动化与发布门禁

**目标**：历史问题固化为版本化回归集，批量评估控制并发/费用，CI 中自动门禁。

### 步骤 9.1 回归集管理
新建 `regression/RegressionDatasetManager.java`：
- 从 Dataset 中筛选 `labels contains "regression"` 的样本，按 `version` 固化（Git tag + Langfuse dataset version）。
- 新增失败样本自动进入候选集，人工确认后纳入。

### 步骤 9.2 批量执行器
新建 `regression/BatchEvaluationJob.java`（Spring Batch）：

```java
@Bean
public Job batchEvaluationJob(Step step) { return jobBuilderFactory.get("batchEval").start(step).build(); }

// 并发控制：
private final Semaphore semaphore = new Semaphore(maxConcurrency);
// 费用控制：
private final AtomicLong tokenBudget = new AtomicLong(budget);
if (tokenBudget.get() - cost < 0) throw new BudgetExceededException();
```

### 步骤 9.3 退化判定
新建 `regression/RegressionAnalyzer.java`：
- 同配置重复运行 N 次，计算均值/标准差/置信区间。
- 三分类：`REGRESSION`（统计显著下降）、`FLUCTUATION`（区间内波动）、`EVAL_FAILURE`（Judge 调用失败/超时）。

```java
if (judgeFailed) return EVAL_FAILURE;
if (newMean < baselineMean - 1.96 * se) return REGRESSION;
return FLUCTUATION;
```

### 步骤 9.4 报告与门禁
新建 `regression/RegressionReport.java`：输出关联样本与 traceId 的报告（Markdown + JSON）。
新建 `regression/CiGateChecker.java`：提供 `GET /gate/status`；CI 中 curl 该接口，失败条件（关键规则 fail / 退化）返回非 200 阻断发布。

### 步骤 9.5 自测验收
- 模拟一次退化与一次评价失败，报告正确分类。
- 重复运行两次，输出评分波动对比。
- 模拟门禁失败，确认 CI 流程被阻断。
- 产出《9 周可观测体系总览与运维手册》。

**交付物**：`RegressionDatasetManager`、`BatchEvaluationJob`、`RegressionAnalyzer`、`RegressionReport`、`CiGateChecker` + 运维手册。

---

## 附录：9 个任务速查表

| 任务 | 周 | 核心 Java 类 | 关键产物 |
|---|---|---|---|
| 1 | W1 | `TraceScope`/`ChatTraceService`/`OpenTelemetryConfig` | 首条 Trace + 证据 |
| 2 | W2 | `MetadataEnricher`/`PromptVersionManager`/`ABExperimentRunner` | 对照报告 |
| 3 | W3 | `SessionInterceptor`/`BaggagePropagator`/`FeedbackService` | Session + 评分 |
| 4 | W4 | `TraceFailureClassifier`/`LangfuseDatasetSync` | 版本化 Dataset |
| 5 | W5 | `RuleEvaluator`/`LlmJudge`/`JudgeCalibrator` | 分层评估 + Kappa |
| 6 | W6 | `GenAiAttributes`/`TraceContextPropagator` | 标准化 + 多后端 |
| 7 | W7 | `Redactor`/`SamplingPolicy`/`StreamingSpanGuard` | 生产治理 + 告警 |
| 8 | W8 | `ComplaintTraceFinder`/`ChangeStateMachine` | 改进闭环 + 留痕 |
| 9 | W9 | `BatchEvaluationJob`/`RegressionAnalyzer`/`CiGateChecker` | 回归门禁 |

> **执行建议**：任务 1→9 严格串行，每周以「自测验收」为完成门槛；任务 6 的属性映射层需在任务 1 建常量时就预留改造入口，避免后期返工。
