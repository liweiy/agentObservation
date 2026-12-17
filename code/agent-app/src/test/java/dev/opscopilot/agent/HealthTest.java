package dev.opscopilot.agent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.profiles.active=demo")
@org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability
@AutoConfigureMockMvc
class HealthTest {
    @Test
    void exposesProbesAndMetrics(@Autowired MockMvc mvc) throws Exception {
        for (String path : new String[] {"health/liveness", "health/readiness", "prometheus"}) {
            mvc.perform(get("/actuator/" + path)).andExpect(status().isOk());
        }
    }

    @Test
    void checksEvidenceAndValidatesInput(@Autowired MockMvc mvc) throws Exception {
        for (String text : new String[]{"标准版退款期", "其他问题", " "}) {
            var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .post("/v1/turns").contentType("application/json")
                    .content("{\"text\":\"" + text + "\"}");
            if (text.isBlank()) {
                mvc.perform(request).andExpect(status().isBadRequest());
            } else {
                String expected = text.equals("其他问题") ? "暂无有效依据" : "7 天内。";
                mvc.perform(request).andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.answer").value(expected));
            }
        }
    }
}
