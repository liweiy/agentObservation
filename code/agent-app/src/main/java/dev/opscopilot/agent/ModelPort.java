package dev.opscopilot.agent;

import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

interface ModelPort {
    enum Scenario { NORMAL, MODEL_TIMEOUT, EMPTY_EVIDENCE, INVALID_JSON_RETRY }
    record Reply(String text, String model, Long input, Long output, String finish) {}
    class Timeout extends RuntimeException {}
    class InvalidResponse extends RuntimeException {}
    class UpstreamFailure extends RuntimeException {}
    String name();
    Reply chat(Prompt prompt, Scenario scenario, int attempt);
}

@Component
@Profile("demo & !live")
class DemoModel implements ModelPort {
    public String name() { return "demo-stub"; }

    public Reply chat(Prompt prompt, Scenario scenario, int attempt) {
        if (scenario == Scenario.MODEL_TIMEOUT) throw new Timeout();
        if (scenario == Scenario.INVALID_JSON_RETRY && attempt == 1) throw new InvalidResponse();
        String text = scenario == Scenario.EMPTY_EVIDENCE ? "14 天内。" :
                prompt.getInstructions().getFirst().getText().contains("标准版退款期为7天") ? "7 天内。" : "30 天内。";
        return new Reply(text, name(), 24L, 5L, "stop");
    }
}
