package dev.opscopilot.agent;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

@Component
class Prices {
    record Rate(String provider, String model, LocalDate date, BigDecimal input, BigDecimal output, BigDecimal cached) {
        BigDecimal cost(Long in, Long out, Long cache) {
            if (in == null || out == null || cache == null || cache < 0 || cache > in || out < 0) return null;
            return input.multiply(BigDecimal.valueOf(in-cache)).add(output.multiply(BigDecimal.valueOf(out)))
                    .add(cached.multiply(BigDecimal.valueOf(cache))).movePointLeft(6);
        }
    }
    private final List<Rate> rates;
    Prices() throws IOException {
        rates = new ClassPathResource("prices.csv").getContentAsString(StandardCharsets.UTF_8)
                .lines().skip(1).map(line -> line.split(",")).map(a -> new Rate(a[0],a[1],LocalDate.parse(a[2]),
                        new BigDecimal(a[3]),new BigDecimal(a[4]),new BigDecimal(a[5]))).toList();
    }
    Rate lookup(String provider, String model, LocalDate day) {
        return rates.stream().filter(r -> r.provider.equals(provider) && r.model.equals(model) && !r.date.isAfter(day))
                .max(Comparator.comparing(Rate::date)).orElse(null);
    }
}
