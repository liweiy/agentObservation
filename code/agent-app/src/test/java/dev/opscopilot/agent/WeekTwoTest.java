package dev.opscopilot.agent;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.profiles.active=demo")
@AutoConfigureMockMvc
class WeekTwoTest {
    @Test void prices() throws Exception {
        var prices = new Prices();
        var rate = prices.lookup("demo","demo-stub",LocalDate.of(2026,1,1));
        assertThat(rate.cost(24L,5L,0L)).isEqualByComparingTo("0.000039");
        assertThat(rate.cost(24L,5L,4L)).isEqualByComparingTo("0.000036");
        assertThat(rate.cost(null,5L,0L)).isNull();
        assertThat(prices.lookup("demo","demo-stub",LocalDate.of(2024,1,1))).isNull();
        assertThat(prices.lookup("demo","other",LocalDate.now())).isNull();
    }

    @Test void replay(@Autowired MockMvc mvc) throws Exception {
        mvc.perform(post("/chat").contentType("application/json").content("""
            {"text":"标准版退款","scenario":"INVALID_JSON_RETRY","experiment":{"id":"w2-unit","arm":"B","sample":"s01"}}
            """)).andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("7 天内。[P1/v2#1]"));
        mvc.perform(get("/v1/runs?arm=B&prompt_version=v2&model=demo-stub&flag=retry"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].summary.stages[3].duplicate").value(true))
                .andExpect(jsonPath("$[0].summary.stages[2].output").value(2));
        mvc.perform(post("/chat").contentType("application/json").content("""
            {"text":"退款","experiment":{"id":"w2-unit","arm":"C","sample":"s00"}}
            """)).andExpect(status().isBadRequest());
    }
}
