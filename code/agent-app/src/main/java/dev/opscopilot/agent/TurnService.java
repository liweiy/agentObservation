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
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static dev.opscopilot.telemetry.SpanRecorder.observe;

@Service
@Profile({"demo", "live"})
class TurnService {
    record Answer(UUID messageId, UUID runId, String traceId, String answer, List<String> citations, String status) {}

    private final MeterRegistry metrics;
    private final ModelPort model;
    private final EvidenceStore store;

    TurnService(MeterRegistry metrics, ModelPort model, EvidenceStore store) {
        this.metrics = metrics;
        this.model = model;
        this.store = store;
    }

    Answer answer(String question, ModelPort.Scenario scenario, Consumer<Answer> writer) {
        return observe("agent.request", () -> {
            var root = Span.current();
            var id = UUID.randomUUID();
            var run = UUID.randomUUID();
            root.setAttribute("app.message_id", id.toString()).setAttribute("app.run_id", run.toString());
            var ctx = root.getSpanContext();
            String trace = ctx.isValid() ? ctx.getTraceId() : null;
            String outcome = "failed";
            List<String> ids = List.of();
            try {
                var hits = observe("retrieval.search", () -> store.search(
                        scenario == ModelPort.Scenario.EMPTY_EVIDENCE ? "" : question));
                ids = hits.stream().map(EvidenceStore.Hit::id).toList();
                String text = "暂无有效依据";
                if (hits.isEmpty() && scenario != ModelPort.Scenario.EMPTY_EVIDENCE) {
                    outcome = "abstained";
                } else {
                    var prompt = new Prompt(List.of(new SystemMessage("仅按以下资料回答，缺少依据时明确拒答。"
                            + hits.stream().map(EvidenceStore.Hit::body).toList()), new UserMessage(question)));
                    try {
                        text = generate(prompt, scenario);
                        outcome = hits.isEmpty() ? "unsupported" : "completed";
                    } catch (ModelPort.Timeout | ModelPort.InvalidResponse | ModelPort.UpstreamFailure failure) {
                        root.setStatus(StatusCode.ERROR).setAttribute("error.type", failure.getClass().getName());
                        outcome = failure instanceof ModelPort.Timeout ? "timeout" : "failed";
                        text = null;
                    }
                }
                var result = new Answer(id, run, trace, text, ids, outcome);
                writer.accept(result);
                return result;
            } catch (UncheckedIOException disconnected) {
                outcome = "cancelled";
                throw disconnected;
            } finally {
                var row = new EvidenceStore.Message(id, run, trace, outcome, String.join(",", ids));
                root.setAttribute("app.outcome", outcome);
                metrics.counter("agent.turns", "outcome", outcome).increment();
                observe("message.persist", () -> { store.save(row); return row; });
            }
        });
    }

    private String generate(Prompt prompt, ModelPort.Scenario scenario) {
        for (int i = 1; ; i++) {
            int attempt = i;
            try {
                return observe("llm.chat", () -> {
                    var span = Span.current().setAttribute("app.attempt", (long) attempt)
                            .setAttribute("gen_ai.operation.name", "chat")
                            .setAttribute("gen_ai.request.model", model.name())
                            .setAttribute("gen_ai.request.temperature", 0.0)
                            .setAttribute("langfuse.observation.type", "generation");
                    metrics.counter("agent.model.attempts").increment();
                    var reply = model.chat(prompt, scenario, attempt);
                    span.setAttribute("gen_ai.response.model", reply.model())
                            .setAttribute(AttributeKey.stringArrayKey("gen_ai.response.finish_reasons"), List.of(reply.finish()));
                    if (reply.input() != null) span.setAttribute("gen_ai.usage.input_tokens", reply.input());
                    if (reply.output() != null) span.setAttribute("gen_ai.usage.output_tokens", reply.output());
                    return reply.text();
                });
            } catch (ModelPort.InvalidResponse invalid) {
                if (attempt >= 2) throw invalid;
            }
        }
    }
}
