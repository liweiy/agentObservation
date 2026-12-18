package dev.opscopilot.agent;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** 合成文档检索与最小消息索引。只保存标识、引用和终态，完整会话证据由 ConversationApi 另存。 */
@Repository
class EvidenceStore {
    record Hit(String id, String body, double score) {}
    record Message(UUID messageId, UUID runId, String traceId, String outcome, String chunkIds) {}
    private final JdbcClient db;

    EvidenceStore(JdbcClient db) {
        this.db = db;
    }

    List<Hit> search(String question) {
        // Small product catalogue: filter on product and policy before ranking.
        var hits = db.sql("""
                SELECT chunk_id, body FROM knowledge_chunk
                WHERE active AND snapshot_id = 'kb-v2' ORDER BY chunk_id
                """).query((rs, row) -> {
            String body = rs.getString("body");
            // 本夹具用商品和政策两个关键词计分，各占一半。这里没有调用向量数据库。
            double score = List.of("标准版", "专业版", "退款").stream()
                    .filter(t -> question.contains(t) && body.contains(t)).count() / 2.0;
            return new Hit(rs.getString("chunk_id"), body, score);
        }).list().stream().filter(h -> h.score() >= 1).limit(3).toList();
        Span.current().setAttribute("app.kb.snapshot", "kb-v2")
                .setAttribute("app.retrieval.hit_count", (long) hits.size())
                .setAttribute(AttributeKey.stringArrayKey("app.retrieval.chunk_ids"), hits.stream().map(Hit::id).toList())
                .setAttribute(AttributeKey.doubleArrayKey("app.retrieval.scores"), hits.stream().map(Hit::score).toList());
        return hits;
    }

    void save(Message m) {
        Span.current().setAttribute("app.message_id", m.messageId().toString());
        db.sql("INSERT INTO agent_message(message_id,run_id,trace_id,outcome,chunk_ids) VALUES (?,?,?,?,?)")
                .params(m.messageId(), m.runId(), m.traceId(), m.outcome(), m.chunkIds()).update();
    }

    Message find(UUID id) {
        return db.sql("SELECT message_id,run_id,trace_id,outcome,chunk_ids FROM agent_message WHERE message_id=?")
                .param(id).query(Message.class).optional().orElse(null);
    }
}
