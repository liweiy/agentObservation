package dev.opscopilot.agent;

import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 模型适配边界。Reply 的可空用量表示供应商未提供，不能按免费调用统计。Scenario 只用于合成测试。 */
interface ModelPort {
    enum Scenario { NORMAL, MODEL_TIMEOUT, EMPTY_EVIDENCE, INVALID_JSON_RETRY, REPEAT_SEARCH, SLOW }
    record Reply(String text, String model, Long input, Long output, Long cached, String finish) {}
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
        // 首次返回有用量但正文无效的结果，以便验证重试时不会漏记第一次费用。
        if (scenario == Scenario.INVALID_JSON_RETRY && attempt == 1)
            return new Reply(null, name(), 24L, 2L, 0L, "invalid_json");
        if (scenario == Scenario.SLOW) java.util.concurrent.locks.LockSupport.parkNanos(130_000_000);
        String system = prompt.getInstructions().getFirst().getText();
        boolean cite = system.contains("回答末尾必须附上来源编号");
        String text = scenario == Scenario.EMPTY_EVIDENCE ? "14 天内。" :
                prompt.getInstructions().getFirst().getText().contains("标准版退款期为7天") ? "7 天内。" : "30 天内。";
        if (cite && scenario == Scenario.EMPTY_EVIDENCE) text = "暂无有效依据";
        else if (cite) text += system.contains("P1/v2#1") ? "[P1/v2#1]" : "[P2/v1#1]";
        return new Reply(text, name(), cite ? 28L : 24L, cite ? 8L : 5L, 0L, "stop");
    }
}
