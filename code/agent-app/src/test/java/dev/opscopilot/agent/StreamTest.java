package dev.opscopilot.agent;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class StreamTest {
    private final OpenAiModel model = new OpenAiModel(new com.fasterxml.jackson.databind.ObjectMapper(),
            URI.create("https://example.invalid"),"test","stub");

    @Test void finalUsage() throws Exception {
        var data = """
                data: {"choices":[{"delta":{"content":"七"}}]}

                data: {"choices":[{"delta":{"content":"天"},"finish_reason":"stop"}]}

                data: {"choices":[],"usage":{"prompt_tokens":13,"completion_tokens":2,"prompt_tokens_details":{"cached_tokens":5}}}

                data: [DONE]
                """;
        var output = new StringBuilder();
        var reply = model.readStream(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)),output::append);
        assertThat(output.toString()).isEqualTo("七天");
        assertThat(reply).isEqualTo(new ModelPort.Reply("七天","stub",13L,2L,5L,"stop"));
    }

    @Test void incomplete() {
        assertThatThrownBy(() -> model.readStream(new ByteArrayInputStream(new byte[0]),s -> {}))
                .isInstanceOf(ModelPort.InvalidResponse.class);
    }
}
