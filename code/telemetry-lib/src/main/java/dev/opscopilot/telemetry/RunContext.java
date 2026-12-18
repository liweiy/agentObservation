package dev.opscopilot.telemetry;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.ContextKey;
import java.util.Map;
import java.util.Set;

public record RunContext(Map<String,String> fields) {
    static final ContextKey<RunContext> KEY = ContextKey.named("agent.run");
    private static final Set<String> ALLOWED = Set.of("run_id","experiment_id","arm","sample_id",
            "prompt_id","prompt_version","prompt_hash","kb_snapshot_id","retrieval_hash",
            "embedding_hash","provider","model","params_hash","build_version","environment");

    public RunContext {
        fields = Map.copyOf(fields);
        if (!fields.keySet().equals(ALLOWED)) throw new IllegalArgumentException("Invalid trace schema");
    }

    void attach(Span span, String name) {
        fields.forEach((key,value) -> {
            span.setAttribute("app." + key, value);
            span.setAttribute("langfuse.trace.metadata." + key, value);
        });
        if (name.equals("llm.chat")) span.setAttribute("langfuse.observation.type", "generation");
    }

    public static void flags(String flags) {
        Span.current().setAttribute("app.flags", flags).setAttribute("langfuse.trace.metadata.flags", flags);
    }
}
