package dev.opscopilot.marketing;

import io.opentelemetry.api.trace.Span;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.math.*;
import java.time.*;
import java.util.*;

import static dev.opscopilot.telemetry.SpanRecorder.observe;

/** 按活动、地域、平台和时间区间汇总固定账本。只支持 CNY，不访问真实支付或营销系统。 */
@RestController
@Profile("sandbox")
class QueryApi {
    @Value("${MARKETING_TOKEN}") String key;
    record Query(String activity,String metric,String region,String platform,String currency,LocalDate day,ZoneId zone) {}
    record Entry(String activity,String region,String platform,Instant instant,BigDecimal amount) {}
    private static Entry line(String activity,String region,String platform,String instant,String amount) {
        return new Entry(activity,region,platform,Instant.parse(instant),new BigDecimal(amount));
    }
    static final List<Entry> ROWS=List.of(
        line("D11","SOUTH","IOS","2026-11-10T16:00:00Z","100"),
        line("D11","SOUTH","IOS","2026-11-11T05:00:00Z","-20"),
        line("D11","SOUTH","IOS","2026-11-11T16:00:00Z","50"),
        line("D11","SOUTH","ANDROID","2026-11-11T08:00:00Z","40"),
        line("D11","NORTH","IOS","2026-11-11T05:00:00Z","55"),
        line("DAILY","NORTH","IOS","2026-11-11T05:00:00Z","12.345"));

    @PostMapping("/internal/query")
    String query(@RequestBody Query q,@RequestHeader("Authorization") String auth) {
        if(key.length()<32 || !("Bearer "+key).equals(auth)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return observe("marketing.query",()->amount(q));
    }

    static String amount(Query q) {
        if(!Set.of("NET","GROSS").contains(q.metric()) || !Set.of("D11","DAILY").contains(q.activity())
                || !Set.of("ALL","SOUTH").contains(q.region()) || !Set.of("ALL","ANDROID","IOS").contains(q.platform())
                || !"CNY".equals(q.currency()) || q.day()==null || q.zone()==null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // 按当地日期分别取两个零点，再转为 UTC 瞬时值。左闭右开避免跨天重复，兼容夏令时。
        var start=q.day().atStartOfDay(q.zone()).toInstant();
        var end=q.day().plusDays(1).atStartOfDay(q.zone()).toInstant();
        Span.current().setAttribute("app.start",start.toString()).setAttribute("app.end",end.toString())
                .setAttribute("app.metric",q.metric()).setAttribute("app.platform",q.platform());
        return ROWS.stream().filter(e->e.activity().equals(q.activity()))
                .filter(e->q.region().equals("ALL") || e.region().equals(q.region()))
                .filter(e->q.platform().equals("ALL") || e.platform().equals(q.platform()))
                .filter(e->!e.instant().isBefore(start) && e.instant().isBefore(end))
                .map(Entry::amount).filter(a->q.metric().equals("NET") || a.signum()>0)
                .reduce(BigDecimal.ZERO,BigDecimal::add).setScale(2,RoundingMode.HALF_UP).toPlainString();
    }
}
