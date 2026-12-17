package dev.opscopilot.marketing;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability
@AutoConfigureMockMvc
class HealthTest {
    @Test
    void exposesProbesAndMetrics(@Autowired MockMvc mvc) throws Exception {
        for (String path : new String[] {"health/liveness", "health/readiness", "prometheus"}) {
            mvc.perform(get("/actuator/" + path)).andExpect(status().isOk());
        }
    }
}
