package dev.opscopilot.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;

/** 从业务发件箱异步投递评分。数据库更新与远端 HTTP 不在同一事务中，重试复用事件 ID 以吸收重复提交。 */
@Component
@Profile("scores")
@EnableScheduling
class ScoreWorker {
    private final JdbcClient db;
    private final ObjectMapper json;
    private final HttpClient client=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(3)).build();
    @Value("${LF_BASE}") String base;
    @Value("${LF_AUTH}") String auth;
    ScoreWorker(JdbcClient db,ObjectMapper json){this.db=db;this.json=json;}
    record Item(UUID eventId,String traceId,int vote,int attempts) {}

    @Scheduled(fixedDelay=1500)
    void deliver() {
        var items=db.sql("""
                SELECT o.event_id,o.trace_id,e.vote,o.attempts FROM score_outbox o
                JOIN feedback_event e ON o.event_id=e.event_id
                WHERE delivered_at IS NULL AND due_at<=CURRENT_TIMESTAMP AND attempts<8 AND trace_id IS NOT NULL
                ORDER BY ordinal LIMIT 20
                """).query(Item.class).list();
        for(var item:items) {
            // 以旧 attempts 为乐观锁。先写下一次可见时间，进程中断后由其他实例接手。
            int claimed=db.sql("""
                    UPDATE score_outbox SET attempts=attempts+1,due_at=?
                    WHERE event_id=? AND attempts=? AND delivered_at IS NULL
                    """).params(OffsetDateTime.now().plusSeconds(10L<<item.attempts()),item.eventId(),item.attempts()).update();
            if(claimed==0) continue;
            try {
                // 仅传数值和目标 Trace。用户备注留在业务库，不能随评分外发。
                var body=Map.of("id",item.eventId(),"name","user-feedback","traceId",item.traceId(),
                        "value",item.vote(),"dataType","NUMERIC","metadata",Map.of("source","user"));
                var req=HttpRequest.newBuilder(URI.create(base+"/api/public/scores")).timeout(Duration.ofSeconds(6))
                        .header("Authorization",auth).header("Content-Type","application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
                int status=client.send(req,HttpResponse.BodyHandlers.discarding()).statusCode();
                if (status<200 || status>=300) org.slf4j.LoggerFactory.getLogger(ScoreWorker.class).warn("Score HTTP {}",status);
                if(status>=200&&status<300) db.sql("UPDATE score_outbox SET delivered_at=CURRENT_TIMESTAMP WHERE event_id=?")
                        .param(item.eventId()).update();
            } catch(InterruptedException e) {Thread.currentThread().interrupt();return;}
            catch(java.io.IOException ignored) { /* due_at keeps the retry durable */ }
        }
    }
}
