package dev.opscopilot.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.opscopilot.telemetry.RunContext;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Span;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** 记录一次串行问答各阶段的时间和用量。Book 是单请求对象，最终摘要和明细在同一事务内写入。 */
@Component
class RunLedger {
    record Stage(String name, String spanId, String fingerprint, long us, Long input, Long output,
                 Long cached, BigDecimal cost, LocalDate priceDate, String model, boolean duplicate) {}
    record Summary(Map<String,String> metadata, List<Stage> stages, long elapsedUs, long gapUs,
                   Long firstOutputUs, String flags) {}
    private final JdbcClient db;
    private final ObjectMapper json;
    private final Prices prices;
    private final MeterRegistry metrics;

    RunLedger(JdbcClient db, ObjectMapper json, Prices prices, MeterRegistry metrics) {
        this.db = db;
        this.json = json;
        this.prices = prices;
        this.metrics = metrics;
    }

    // One synchronous request owns one book. Never share mutable state across turns.
    Book begin(RunContext context) { return new Book(context); }

    class Book {
        final RunContext run;
        final long start = System.nanoTime();
        final List<Stage> stages = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        final Set<String> flags = new TreeSet<>();
        Long firstOutput;
        Book(RunContext run) { this.run = run; }

        <T> T measure(String name, String fingerprint, Supplier<T> action) {
            var span = Span.current();
            // 按阶段和指纹去重，第一次请求与后续物理重试都保留独立用量。
            boolean duplicate = fingerprint != null && !seen.add(name + fingerprint);
            if (fingerprint != null) span.setAttribute("app.fingerprint", fingerprint)
                    .setAttribute("app.duplicate", duplicate);
            long before = System.nanoTime();
            ModelPort.Reply reply = null;
            try {
                T result = action.get();
                if (result instanceof ModelPort.Reply value) {
                    reply = value;
                    if (firstOutput == null && value.text() != null) firstOutput = (System.nanoTime()-start)/1000;
                }
                return result;
            } finally {
                long us = (System.nanoTime()-before)/1000;
                metrics.timer("agent.stage","stage",name).record(us, TimeUnit.MICROSECONDS);
                String model = reply == null ? run.fields().get("model") : reply.model();
                var price = prices.lookup(run.fields().get("provider"), model, LocalDate.now(ZoneOffset.UTC));
                BigDecimal cost = reply == null || price == null ? null :
                        price.cost(reply.input(),reply.output(),reply.cached());
                if (name.equals("llm.chat")) {
                    if (duplicate) flags.add("retry");
                    if (cost == null) flags.add("unknown_cost");
                    span.setAttribute("app.cost_usd", cost == null ? "unknown" : cost.toPlainString());
                    if (reply != null && reply.input()!=null && reply.output()!=null) {
                        metrics.counter("agent.tokens","direction","input").increment(reply.input());
                        metrics.counter("agent.tokens","direction","output").increment(reply.output());
                        if (us >= 100000 && reply.input()+reply.output() < 64) flags.add("slow_low_tokens");
                    }
                } else if (duplicate) flags.add("repeat_search");
                stages.add(new Stage(name,span.getSpanContext().getSpanId(),fingerprint,us,
                        reply == null ? null : reply.input(),reply == null ? null : reply.output(),
                        reply == null ? null : reply.cached(),cost,cost == null ? null : price.date(),model,duplicate));
            }
        }

        Summary finish(String outcome) {
            flags.add(outcome);
            var total = stages.stream().map(Stage::cost).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
            if (total.compareTo(new BigDecimal("0.000070")) > 0) flags.add("high_cost");
            String labels = String.join(",",flags);
            RunContext.flags(labels);
            long elapsed = (System.nanoTime()-start)/1000;
            // 仅适用于串行且阶段不重叠的实现。并行改造时应改用时间区间并集。
            long gap = elapsed - stages.stream().mapToLong(Stage::us).sum();
            Span.current().setAttribute("app.elapsed_us",elapsed).setAttribute("app.gap_us",gap);
            if (firstOutput!=null) Span.current().setAttribute("app.first_output_us",firstOutput);
            return new Summary(run.fields(),List.copyOf(stages),elapsed,gap,firstOutput,labels);
        }
    }

    @Transactional
    public void save(UUID id, Summary s) {
        try {
            db.sql("INSERT INTO run_summary VALUES (?,?,?,?,?,?)")
                    .params(id,json.writeValueAsString(s.metadata()),s.elapsedUs(),s.gapUs(),s.firstOutputUs(),s.flags()).update();
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
        int seq=0;
        for (var a:s.stages()) db.sql("INSERT INTO run_stage VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)")
                .params(id,++seq,a.name(),a.spanId(),a.fingerprint(),a.us(),a.input(),a.output(),
                        a.cached(),a.cost(),a.priceDate(),a.model(),a.duplicate()).update();
    }
}
