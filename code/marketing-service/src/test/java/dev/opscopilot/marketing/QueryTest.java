package dev.opscopilot.marketing;

import java.time.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class QueryTest {
    @Test void verifyBoundaries(){
        var day=LocalDate.of(2026,11,11);
        var zone=ZoneId.of("Asia/Shanghai");
        assertThat(QueryApi.amount(new QueryApi.Query("D11","NET","SOUTH","IOS","CNY",day,zone))).isEqualTo("80.00");
        assertThat(QueryApi.amount(new QueryApi.Query("D11","GROSS","SOUTH","IOS","CNY",day,ZoneOffset.UTC))).isEqualTo("50.00");
        assertThat(QueryApi.amount(new QueryApi.Query("DAILY","NET","ALL","ALL","CNY",day,zone))).isEqualTo("12.35");
        assertThatThrownBy(()->QueryApi.amount(new QueryApi.Query("D11","NET","ALL","ALL","USD",day,zone)))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }
}
