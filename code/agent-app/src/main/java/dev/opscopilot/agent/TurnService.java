package dev.opscopilot.agent;

import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.io.UncheckedIOException;
import java.util.*;
import dev.opscopilot.telemetry.*;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import static dev.opscopilot.agent.PromptCatalog.digest;
import java.util.UUID;
import java.util.function.Consumer;

import static dev.opscopilot.telemetry.SpanRecorder.observe;

/** 组织单轮检索、提示词、模型调用和证据落库。运行状态只存放在本次调用，避免并发请求共享账本。 */
@Service
@Profile({"demo", "live"})
class TurnService {
    record Answer(UUID messageId, UUID runId, String traceId, String answer, List<String> citations, String status) {}

    private final MeterRegistry metrics;
    private final ModelPort model;
    private final EvidenceStore store;

    record Experiment(@NotNull @Pattern(regexp="w2-[a-z0-9-]{1,32}") String id,
                      @NotNull @Pattern(regexp="[AB]") String arm,
                      @NotNull @Pattern(regexp="s[0-9]{2}") String sample) {}
    private final PromptCatalog prompts;
    private final RunLedger ledger;
    @Value("${PROMPT_VERSION:v1}") private String defaultVersion;
    @Value("${BUILD_VERSION:0.1.0-SNAPSHOT}") private String build;
    @Value("${APP_ENV:local}") private String environment;

    TurnService(MeterRegistry metrics, ModelPort model, EvidenceStore store, PromptCatalog prompts, RunLedger ledger) {
        this.prompts = prompts;
        this.ledger = ledger;
        this.metrics = metrics;
        this.model = model;
        this.store = store;
    }

    Answer answer(String question, ModelPort.Scenario scenario, Consumer<Answer> writer) {
        return answer(question,scenario,null,writer);
    }

    Answer answer(String question, ModelPort.Scenario scenario, Experiment exp, Consumer<Answer> writer) {
        return answer(question,scenario,exp,null,writer);
    }

    interface Stream {
        void begin(UUID message, UUID run);
        void delta(String chunk);
    }

    Answer answer(String question, ModelPort.Scenario scenario, Experiment exp, Stream stream, Consumer<Answer> writer) {
        var run = UUID.randomUUID();
        var snap = prompts.get(exp == null ? defaultVersion : exp.arm().equals("A") ? "v1" : "v2");
        var fields = new TreeMap<String,String>();
        fields.put("run_id",run.toString());
        fields.put("experiment_id",exp == null ? "none" : exp.id());
        fields.put("arm", exp == null ? "none" : exp.arm());
        fields.put("sample_id",exp == null ? "none" : exp.sample());
        fields.put("prompt_id","refund");
        fields.put("prompt_version",snap.version());
        fields.put("prompt_hash",snap.hash());
        fields.put("kb_snapshot_id","kb-v2");
        fields.put("retrieval_hash",digest("product-policy-v1:active:threshold=1:k=3"));
        fields.put("embedding_hash",digest("none"));
        fields.put("provider",model instanceof DemoModel ? "demo" : "openai-compatible");
        fields.put("model",model.name());
        fields.put("params_hash",digest("temperature=0;stream="+(stream!=null)));
        fields.put("build_version",build);
        fields.put("environment",environment);
        // 在创建根业务 Span 前冻结版本和实验组。后续子 Span 从 OTel Context 读取同一份属性。
        var context = new RunContext(fields);
        return SpanRecorder.run(context, () -> {
            var book = ledger.begin(context);
            var root = Span.current();
            var id = UUID.randomUUID();

            root.setAttribute("app.message_id", id.toString()).setAttribute("app.run_id", run.toString());
            var ctx = root.getSpanContext();
            String trace = ctx.isValid() ? ctx.getTraceId() : null;
            String outcome = "failed";
            List<String> ids = List.of();
            try {
                if (stream!=null) stream.begin(id,run);
                String query = scenario == ModelPort.Scenario.EMPTY_EVIDENCE ? "" : question;
                // 加入 run ID 限定单轮去重范围。跨请求相同问题不会共享可追踪指纹。
                String key = digest(run + "|" + query.strip() + "|" + fields.get("kb_snapshot_id") + fields.get("retrieval_hash"));
                java.util.function.Supplier<List<EvidenceStore.Hit>> search = () -> observe("retrieval.search",
                        () -> book.measure("retrieval.search",key,() -> store.search(query)));
                if (scenario == ModelPort.Scenario.REPEAT_SEARCH) search.get();
                var hits = search.get();
                if (hits.isEmpty()) book.flags.add("zero_hits");
                ids = hits.stream().map(EvidenceStore.Hit::id).toList();
                String text = "暂无有效依据";
                if (hits.isEmpty() && scenario != ModelPort.Scenario.EMPTY_EVIDENCE) {
                    outcome = "abstained";
                } else {
                    var prompt = book.measure("context.assemble",null,() -> new Prompt(List.of(
                            new SystemMessage(snap.body().replace("{{context}}",
                                    hits.stream().map(h -> h.id()+":"+h.body()).toList().toString())), new UserMessage(question))));
                    try {
                        text = generate(prompt, scenario, stream, book, digest(key + snap.hash() + hits + model.name() + fields.get("params_hash")));
                        outcome = hits.isEmpty() ? ("暂无有效依据".equals(text) ? "abstained" : "unsupported") : "completed";
                    } catch (ModelPort.Timeout | ModelPort.InvalidResponse | ModelPort.UpstreamFailure failure) {
                        root.setStatus(StatusCode.ERROR).setAttribute("error.type", failure.getClass().getName());
                        outcome = failure instanceof ModelPort.Timeout ? "timeout" : "failed";
                        text = null;
                    }
                }
                if (stream!=null && text!=null && (!(model instanceof OpenAiModel) || book.firstOutput == null))
                    text.codePoints().forEach(cp -> stream.delta(Character.toString(cp)));
                var result = new Answer(id, run, trace, text, ids, outcome);
                writer.accept(result);
                return result;
            } catch (UncheckedIOException disconnected) {
                outcome = "cancelled";
                throw disconnected;
            } finally {
                // 放在 finally 中，失败和客户端断连也应留下索引。消息与账本分开提交，排障时需分别查询。
                var row = new EvidenceStore.Message(id, run, trace, outcome, String.join(",", ids));
                root.setAttribute("app.outcome", outcome);
                metrics.counter("agent.turns", "outcome", outcome).increment();
                observe("message.persist", () -> book.measure("message.persist", null, () -> { store.save(row); return row; }));
                ledger.save(run,book.finish(outcome));
            }
        });
    }

    private String generate(Prompt prompt, ModelPort.Scenario scenario, Stream stream, RunLedger.Book book, String key) {
        for (int i = 1; ; i++) {
            int attempt = i;
            try {
                return observe("llm.chat", () -> {
                    var span = Span.current().setAttribute("app.attempt", (long) attempt)
                            .setAttribute("gen_ai.operation.name", "chat")
                            .setAttribute("gen_ai.request.model", model.name())
                            .setAttribute("gen_ai.request.temperature", 0.0);
                    metrics.counter("agent.model.attempts").increment();
                    var reply = book.measure("llm.chat",key,() -> {
                        if (stream == null || !(model instanceof OpenAiModel live)) return model.chat(prompt, scenario, attempt);
                        long before = System.nanoTime();
                        return live.call(prompt,chunk -> {
                            // TTFT 从本次物理调用开始，账本的首次输出从整个请求开始，两个时间不能直接混用。
                            if (book.firstOutput == null) {
                                long now = System.nanoTime();
                                book.firstOutput = (now-book.start)/1000;
                                span.setAttribute("app.ttft_us",(now-before)/1000);
                                metrics.timer("agent.ttft").record(now-before,java.util.concurrent.TimeUnit.NANOSECONDS);
                            }
                            stream.delta(chunk);
                        });
                    });
                    span.setAttribute("gen_ai.response.model", reply.model())
                            .setAttribute(AttributeKey.stringArrayKey("gen_ai.response.finish_reasons"), List.of(reply.finish()));
                    if (reply.input() != null) span.setAttribute("gen_ai.usage.input_tokens", reply.input());
                    if (reply.output() != null) span.setAttribute("gen_ai.usage.output_tokens", reply.output());
                    if (reply.text() == null) throw new ModelPort.InvalidResponse();
                    return reply.text();
                });
            } catch (ModelPort.InvalidResponse invalid) {
                // 只有未输出的格式错误允许再试一次，避免已推送的文本在客户端重复出现。
                if (attempt >= 2 || book.firstOutput != null) throw invalid;
            }
        }
    }
}
