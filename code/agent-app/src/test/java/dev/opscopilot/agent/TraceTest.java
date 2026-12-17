package dev.opscopilot.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.io.*;
import java.nio.file.*;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = "spring.profiles.active=demo")
@AutoConfigureMockMvc
class TraceTest {
    static final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    static final SdkTracerProvider provider = SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired EvidenceStore store;
    @Autowired TurnService service;

    @BeforeAll static void setup() {
        GlobalOpenTelemetry.resetForTest();
        OpenTelemetrySdk.builder().setTracerProvider(provider).buildAndRegisterGlobal();
    }
    @AfterAll static void close() {
        provider.close();
        GlobalOpenTelemetry.resetForTest();
    }
    @BeforeEach void reset() { exporter.reset(); }

    @ParameterizedTest
    @CsvSource({"NORMAL,completed,200,normal","MODEL_TIMEOUT,timeout,504,timeout",
            "EMPTY_EVIDENCE,unsupported,200,unsupported","INVALID_JSON_RETRY,completed,200,retry"})
    void trace(String scenario, String outcome, int http, String file) throws Exception {
        String question = "标准版几天内能退款？";
        var response = mvc.perform(post("/chat").contentType("application/json")
                .content(json.writeValueAsString(Map.of("text", question,"scenario",scenario))))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(http);
        var result = json.readValue(response.getContentAsByteArray(), TurnService.Answer.class);
        assertThat(result.status()).isEqualTo(outcome);
        assertThat(result.traceId()).matches("[0-9a-f]{32}");
        var row = store.find(result.messageId());
        assertThat(row.traceId()).isEqualTo(result.traceId());
        assertThat(row.runId()).isEqualTo(result.runId());
        assertThat(row.outcome()).isEqualTo(outcome);
        provider.forceFlush();
        var spans = exporter.getFinishedSpanItems();
        var root = spans.getLast();
        assertThat(root.getName()).isEqualTo("agent.request");
        assertThat(root.getStatus().getStatusCode()).isEqualTo(http == 504 ? StatusCode.ERROR : StatusCode.UNSET);
        assertThat(spans).hasSize(file.equals("retry") ? 5 : 4);
        assertThat(spans.getFirst().getName()).isEqualTo("retrieval.search");
        assertThat(spans.get(spans.size()-2).getName()).isEqualTo("message.persist");
        for (var span : spans) {
            assertThat(span.getTraceId()).isEqualTo(result.traceId());
            if (span != root) assertThat(span.getParentSpanId()).isEqualTo(root.getSpanId());
            assertThat(span.getAttributes().toString()).doesNotContain(question, "MODEL_TIMEOUT", "EMPTY_EVIDENCE");
        }
        var calls = spans.stream().filter(s -> s.getName().equals("llm.chat")).toList();
        var last = calls.getLast();
        assertThat(last.getAttributes().get(AttributeKey.stringKey("gen_ai.response.model")) == null)
                .isEqualTo(http == 504);
        if (http != 504) {
            assertThat(last.getAttributes().get(AttributeKey.longKey("gen_ai.usage.input_tokens"))).isEqualTo(24);
            assertThat(last.getAttributes().get(AttributeKey.longKey("gen_ai.usage.output_tokens"))).isEqualTo(5);
        }
        if (file.equals("retry")) assertThat(calls.getFirst().getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        if (file.equals("normal")) assertThat(result.citations()).containsExactly("P1/v2#1");
        if (file.equals("unsupported")) assertThat(result.citations()).isEmpty();
        String analysis = diagnose(spans.getFirst(), calls);
        assertThat(analysis).contains(switch(file) {
            case "unsupported" -> "无依据";
            case "timeout" -> "超时";
            case "retry" -> "重试";
            default -> "正常";
        });
        String dir = System.getProperty("w1.reports");
        if (dir != null) {
            var md = new StringBuilder("# 合成请求证据 · " + file + "\n\n内存导出器实验，非远端入库证明。\n\n")
                    .append(question).append(" → ").append(result.answer() == null ? "无完整输出" : result.answer())
                    .append("\n\nHTTP ").append(http).append("，消息 ").append(result.messageId())
                    .append("，Trace `").append(result.traceId()).append("`\n\n").append(analysis).append("\n\n");
            for (var s : spans) md.append("- ").append(s.getName()).append(" ").append(s.getSpanId())
                    .append(" 父 ").append(s.getParentSpanId()).append(" ").append(s.getStatus().getStatusCode())
                    .append(" ").append((s.getEndEpochNanos()-s.getStartEpochNanos())/1000)
                    .append(" µs `").append(s.getAttributes()).append("`\n");
            Files.writeString(Path.of(dir, "evidence-" + file + ".md"), md);
            if (file.equals("unsupported")) Files.writeString(Path.of(dir, "blind.md"),
                    "# 自动盲判记录\n\n仅将检索与模型 Span 输入判定器，排除场景名、回答与根 Span 结果。\n\nTrace "
                    + result.traceId() + "\n\n" + analysis + "\n\n对照夹具核验通过。零命中无法证明知识库一定缺文档，还需检查过滤条件。\n");
        }
    }

    private String diagnose(SpanData retrieval, List<SpanData> calls) {
        var last = calls.getLast();
        String error = last.getAttributes().get(AttributeKey.stringKey("error.type"));
        if (last.getStatus().getStatusCode() == StatusCode.ERROR)
            return error != null && error.endsWith("Timeout") ? "模型超时，调用失败。" : "待补充证据";
        if (retrieval.getAttributes().get(AttributeKey.longKey("app.retrieval.hit_count")) == 0
                && last.getAttributes().get(AttributeKey.longKey("gen_ai.usage.output_tokens")) > 0)
            return "检索零命中，模型成功生成内容，存在无依据作答风险。";
        return calls.size() > 1 ? "首次结构校验失败，重试成功。" : "命中有效版本，模型正常返回。";
    }

    @Test void cancelled() {
        assertThatThrownBy(() -> service.answer("标准版退款", ModelPort.Scenario.NORMAL,
                a -> { throw new UncheckedIOException(new IOException()); })).isInstanceOf(UncheckedIOException.class);
        var spans = exporter.getFinishedSpanItems();
        assertThat(spans).hasSize(4);
        assertThat(spans.getLast().getAttributes().get(AttributeKey.stringKey("app.outcome"))).isEqualTo("cancelled");
    }

    @Test void streams() throws Exception {
        var response = mvc.perform(post("/v1/turns").contentType("application/json")
                .content("{\"text\":\"标准版退款\",\"stream\":true}")).andReturn().getResponse();
        assertThat(response.getContentAsString()).contains("event: meta", "event: delta", "event: done");
        assertThat(exporter.getFinishedSpanItems()).hasSize(4);
    }
}
