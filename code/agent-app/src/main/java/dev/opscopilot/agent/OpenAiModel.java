package dev.opscopilot.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicBoolean;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

/** 以 Spring AI Prompt 构造 OpenAI 兼容的 HTTPS Chat Completions 请求。上游异常转换为有限类型，避免把原文写入遥测。 */
@Component
@Profile("live")
class OpenAiModel implements ModelPort {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json;
    private final URI endpoint;
    private final String token;
    private final String model;

    OpenAiModel(ObjectMapper json, @Value("${MODEL_ENDPOINT}") URI endpoint,
                @Value("${MODEL_API_KEY}") String token, @Value("${MODEL_NAME}") String model) {
        if (!"https".equals(endpoint.getScheme()) || endpoint.getUserInfo() != null || endpoint.getQuery() != null)
            throw new IllegalArgumentException("HTTPS model endpoint required");
        this.json = json;
        this.endpoint = endpoint;
        this.token = token;
        this.model = model;
    }

    public String name() { return model; }

    public Reply chat(Prompt prompt, Scenario scenario, int attempt) {
        return call(prompt, null);
    }

    Reply call(Prompt prompt, Consumer<String> delta) {
        try {
            var messages = prompt.getInstructions().stream().map(m ->
                    Map.of("role", m.getMessageType().getValue(), "content", m.getText())).toList();
            var payload = new java.util.HashMap<String,Object>();
            payload.put("model", model);
            payload.put("temperature", 0);
            payload.put("messages", messages);
            if (delta != null) {
                payload.put("stream",true);
                payload.put("stream_options",Map.of("include_usage",true));
            }
            var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(payload))).build();
            if (delta != null) {
                var streamed = client.send(request,HttpResponse.BodyHandlers.ofInputStream());
                try (var body = streamed.body()) {
                    if (streamed.statusCode()!=200) throw new UpstreamFailure();
                    var expired = new AtomicBoolean();
                    // 收到响应头后，读取响应体仍可能阻塞。单独限制整个流的读取时间，结束后中断守护线程。
                    var guard = Thread.startVirtualThread(() -> {
                        try {
                            Thread.sleep(12000);
                            expired.set(true);
                            body.close();
                        } catch (InterruptedException | IOException ignored) { }
                    });
                    try {
                        return readStream(body,delta);
                    } catch (IOException | InvalidResponse e) {
                        if (expired.get()) throw new Timeout();
                        throw e;
                    } finally { guard.interrupt(); }
                }
            }
            var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) throw new UpstreamFailure();
            var root = json.readTree(response.body());
            var choice = root.path("choices").path(0);
            var usage = root.path("usage");
            var content = choice.path("message").path("content");
            if (!content.isTextual() || content.asText().isBlank()) throw new InvalidResponse();
            return reply(content.asText(),root.path("model").asText(model),usage,choice.path("finish_reason").asText("unknown"));
        } catch (HttpTimeoutException e) {
            throw new Timeout();
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new InvalidResponse();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UpstreamFailure();
        } catch (IOException e) {
            throw new UpstreamFailure();
        }
    }

    Reply readStream(InputStream input, Consumer<String> delta) throws IOException {
        var reader = new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8));
        var text = new StringBuilder();
        JsonNode usage = json.createObjectNode();
        String actual = model, finish = "unknown";
        for (String line; (line=reader.readLine()) != null;) {
            if (!line.startsWith("data:")) continue;
            String data = line.substring(5).strip();
            if (data.equals("[DONE]")) {
                if (text.isEmpty()) throw new InvalidResponse();
                return reply(text.toString(),actual,usage,finish);
            }
            var event = json.readTree(data);
            if (event.has("error")) throw new UpstreamFailure();
            actual = event.path("model").asText(actual);
            // 最终 usage 块可能只带用量，choices 为空。保留此前累积的正文与结束原因。
            if (event.hasNonNull("usage")) usage = event.get("usage");
            var choice = event.path("choices").path(0);
            finish = choice.path("finish_reason").asText(finish);
            String chunk = choice.path("delta").path("content").asText("");
            if (!chunk.isEmpty()) {
                text.append(chunk);
                delta.accept(chunk);
            }
        }
        throw new InvalidResponse();
    }

    private Reply reply(String text, String actual, JsonNode usage, String finish) {
        return new Reply(text,actual,
                usage.path("prompt_tokens").isIntegralNumber() ? usage.path("prompt_tokens").longValue() : null,
                usage.path("completion_tokens").isIntegralNumber() ? usage.path("completion_tokens").longValue() : null,
                usage.path("prompt_tokens_details").path("cached_tokens").asLong(0),finish);
    }
}
