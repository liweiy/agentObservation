package dev.opscopilot.telemetry;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import java.util.function.Supplier;

/** 封装同步 Span。Java Agent 管理 SDK。Scope 绑定当前线程，流式回调必须在此作用域内完成或显式传播上下文。 */
public final class SpanRecorder {
    private SpanRecorder() {}

    public static <T> T run(RunContext run, Supplier<T> operation) {
        try (Scope ignored = io.opentelemetry.context.Context.current().with(RunContext.KEY, run).makeCurrent()) {
            return observe("agent.request", operation);
        }
    }

    private record Session(java.util.UUID id,int revision) {}
    private static final io.opentelemetry.context.ContextKey<Session> SESSION =
            io.opentelemetry.context.ContextKey.named("session");

    public static <T> T session(java.util.UUID id, int revision, Supplier<T> action) {
        try (Scope ignored = io.opentelemetry.context.Context.current().with(SESSION,new Session(id,revision)).makeCurrent()) {
            return observe("agent.request",action);
        }
    }

    public static <T> T observe(String name, Supplier<T> operation) {
        Span span = GlobalOpenTelemetry.getTracer("dev.opscopilot").spanBuilder(name).startSpan();
        try (Scope ignored = span.makeCurrent()) {
            var context = io.opentelemetry.context.Context.current().get(RunContext.KEY);
            if (context != null) context.attach(span, name);
            // 会话 ID 跨轮稳定，每轮仍继承各自 HTTP 请求的 Trace。
            var session = io.opentelemetry.context.Context.current().get(SESSION);
            if (session!=null) span.setAttribute("session.id",session.id().toString())
                    .setAttribute("langfuse.session.id",session.id().toString())
                    .setAttribute("app.revision",(long)session.revision());
            return operation.get();
        } catch (RuntimeException failure) {
            // 只记录错误类型。异常消息可能含上游正文、请求参数或认证信息。
            span.setStatus(StatusCode.ERROR);
            span.setAttribute("error.type", failure.getClass().getName());
            throw failure;
        } finally {
            span.end();
        }
    }
}
