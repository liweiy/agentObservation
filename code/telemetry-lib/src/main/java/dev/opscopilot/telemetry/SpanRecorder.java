package dev.opscopilot.telemetry;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import java.util.function.Supplier;

/** Synchronous operations only. The Java agent owns the SDK and exporters. */
public final class SpanRecorder {
    private SpanRecorder() {}

    public static <T> T run(RunContext run, Supplier<T> operation) {
        try (Scope ignored = io.opentelemetry.context.Context.current().with(RunContext.KEY, run).makeCurrent()) {
            return observe("agent.request", operation);
        }
    }

    public static <T> T observe(String name, Supplier<T> operation) {
        Span span = GlobalOpenTelemetry.getTracer("dev.opscopilot").spanBuilder(name).startSpan();
        try (Scope ignored = span.makeCurrent()) {
            var context = io.opentelemetry.context.Context.current().get(RunContext.KEY);
            if (context != null) context.attach(span, name);
            return operation.get();
        } catch (RuntimeException failure) {
            span.setStatus(StatusCode.ERROR);
            span.setAttribute("error.type", failure.getClass().getName());
            throw failure;
        } finally {
            span.end();
        }
    }
}
