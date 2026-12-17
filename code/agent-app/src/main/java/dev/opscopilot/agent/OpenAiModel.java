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
import java.util.List;
import java.util.Map;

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
        try {
            var messages = prompt.getInstructions().stream().map(m ->
                    Map.of("role", m.getMessageType().getValue(), "content", m.getText())).toList();
            var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(
                            Map.of("model", model, "temperature", 0, "messages", messages)))).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) throw new UpstreamFailure();
            var root = json.readTree(response.body());
            var choice = root.path("choices").path(0);
            var usage = root.path("usage");
            var content = choice.path("message").path("content");
            if (!content.isTextual() || content.asText().isBlank()) throw new InvalidResponse();
            return new Reply(content.asText(), root.path("model").asText(model),
                    usage.path("prompt_tokens").isIntegralNumber() ? usage.path("prompt_tokens").longValue() : null,
                    usage.path("completion_tokens").isIntegralNumber() ? usage.path("completion_tokens").longValue() : null,
                    choice.path("finish_reason").asText("unknown"));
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
}
