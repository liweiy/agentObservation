package dev.opscopilot.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/** 单轮退款问答的 HTTP 边界。同步请求用 HTTP 状态表达故障，SSE 开始后由终止事件表达结果。 */
@Profile({"demo", "live"})
@RestController
class TurnController {
    record Request(@NotBlank @Size(max = 2000) String text, boolean stream, ModelPort.Scenario scenario,
                   @Valid TurnService.Experiment experiment) {}
    private final TurnService service;
    private final ModelPort model;
    private final EvidenceStore store;
    private final ObjectMapper json;

    TurnController(TurnService service, ModelPort model, EvidenceStore store, ObjectMapper json) {
        this.service = service;
        this.model = model;
        this.store = store;
        this.json = json;
    }

    @GetMapping("/v1/messages/{id}")
    EvidenceStore.Message message(@PathVariable UUID id) {
        if (!(model instanceof DemoModel)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var row = store.find(id);
        if (row == null || "ledger-v1".equals(row.chunkIds())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return row;
    }

    @PostMapping({"/v1/turns", "/chat"})
    TurnService.Answer turn(@Valid @RequestBody Request request, HttpServletResponse response) {
        var scenario = request.scenario() == null ? ModelPort.Scenario.NORMAL : request.scenario();
        if ((request.experiment() != null || scenario != ModelPort.Scenario.NORMAL) && !(model instanceof DemoModel))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // meta 先返回消息标识，后续 delta 按序到达，客户端只在 done 后视为正常完成。
        if (request.stream()) {
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            service.answer(request.text(), scenario, request.experiment(), new TurnService.Stream() {
                public void begin(UUID message, UUID run) {
                    event(response,"meta",Map.of("messageId",message,"runId",run));
                }
                public void delta(String chunk) { event(response,"delta",chunk); }
            }, answer -> {
                event(response, answer.answer() == null ? "error" : "done", answer);
            });
            return null;
        }
        var answer = service.answer(request.text(), scenario, request.experiment(), ignored -> {});
        if ("timeout".equals(answer.status())) response.setStatus(504);
        if ("failed".equals(answer.status())) response.setStatus(502);
        return answer;
    }

    private void event(HttpServletResponse response, String type, Object data) {
        try {
            var output = response.getOutputStream();
            output.write(("event: " + type + "\ndata: " + json.writeValueAsString(data) + "\n\n")
                    .getBytes(StandardCharsets.UTF_8));
            output.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
