package dev.opscopilot.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.*;

/** 演示环境查询账本。先取最新 500 行再做精确匹配，不适合作为全量统计或生产多租户接口。 */
@RestController
@Profile("demo & !live")
class RunQuery {
    record Row(UUID runId, String traceId, String metadata, long elapsedUs, long gapUs,
               Long firstOutputUs, String flags) {}
    record View(String traceId, RunLedger.Summary summary) {}
    private final JdbcClient db;
    private final ObjectMapper json;
    RunQuery(JdbcClient db, ObjectMapper json) { this.db = db; this.json = json; }

    @GetMapping("/v1/runs")
    List<View> search(@RequestParam Map<String,String> filters) throws IOException {
        var views = new ArrayList<View>();
        for (var row : db.sql("""
                SELECT s.*,m.trace_id FROM run_summary s JOIN agent_message m ON s.run_id=m.run_id
                ORDER BY m.created_at DESC LIMIT 500
                """).query(Row.class).list()) {
            Map<String,String> meta = json.readValue(row.metadata(), new com.fasterxml.jackson.core.type.TypeReference<>() {});
            boolean match = filters.entrySet().stream().allMatch(f -> switch (f.getKey()) {
                case "flag" -> Arrays.asList(row.flags().split(",")).contains(f.getValue());
                case "trace_id" -> f.getValue().equals(row.traceId());
                default -> f.getValue().equals(meta.get(f.getKey()));
            });
            if (!match) continue;
            var stages = db.sql("""
                    SELECT stage AS name,span_id,fingerprint,elapsed_us AS us,input_tokens AS input,
                      output_tokens AS output,cached_tokens AS cached,cost_usd AS cost,price_date,model,
                      duplicate_call AS duplicate FROM run_stage WHERE run_id=? ORDER BY seq
                    """).param(row.runId()).query(RunLedger.Stage.class).list();
            views.add(new View(row.traceId(),new RunLedger.Summary(meta,stages,row.elapsedUs(),row.gapUs(),
                    row.firstOutputUs(),row.flags())));
        }
        return views;
    }
}
