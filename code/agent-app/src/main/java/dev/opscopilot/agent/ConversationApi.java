package dev.opscopilot.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.opscopilot.telemetry.SpanRecorder;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Span;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

import static dev.opscopilot.telemetry.SpanRecorder.observe;
import static dev.opscopilot.agent.ConversationState.Command;

/** 营销会话与反馈 API。用户身份由配置的令牌派生，所有消息读取都要回查会话所有者。仅限隔离演示环境。 */
@RestController
@Profile("demo & !live")
@RequestMapping("/v1")
class ConversationApi {
    enum Fault { NONE, ROUTER, CHILD, UTC_GROSS }
    enum Reason { WRONG_PLATFORM, WRONG_METRIC, WRONG_TIME, HELPFUL, OTHER }
    record Input(@NotNull UUID requestId, @Min(0) int revision, @NotBlank @Size(max=60) String text, Fault fault) {}
    record Feedback(@NotNull UUID eventId, int vote, @NotNull Reason reason, @Size(max=300) String note) {}
    record Turn(UUID sessionId, int revision, UUID messageId, String traceId, String spanId,
                Command command, ConversationState before, ConversationState after,
                Map<String,String> route, Map<String,String> query, String answer, String fixture, String build) {}
    record Session(UUID id, int revision, String stateJson) {}
    record Event(UUID eventId, int vote, String reason, UUID messageId) {}

    private final JdbcClient db;
    private final ObjectMapper json;
    private final EvidenceStore store;
    private final MeterRegistry metrics;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(6)).build();
    @Value("${SESSION_TOKENS:}") String tokens;
    @Value("${MARKETING_URL:http://127.0.0.1:8083}") String endpoint;
    @Value("${MARKETING_TOKEN:}") String toolKey;
    @Value("${DEMO_FAULTS:false}") boolean allowFaults;
    @Value("${BUILD_VERSION:local}") String build;

    ConversationApi(JdbcClient db,ObjectMapper json,EvidenceStore store,MeterRegistry metrics) {
        this.db=db; this.json=json; this.store=store; this.metrics=metrics;
    }

    private String owner(String auth) {
        if (auth.startsWith("Bearer ") && auth.length()>=39) {
            String hash=PromptCatalog.digest(auth.substring(7));
            for(String token:tokens.split(",")) {
                if (java.security.MessageDigest.isEqual(hash.getBytes(),PromptCatalog.digest(token).getBytes())) return hash;
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    private Session owned(UUID id,String auth,boolean lock) {
        return db.sql("SELECT id,revision,state_json FROM conversation WHERE id=? AND owner_hash=?"+(lock?" FOR UPDATE":""))
                .params(id,owner(auth)).query(Session.class).optional().orElseThrow(ConversationApi::missing);
    }
    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
    private String encode(Object v) {
        try {return json.writeValueAsString(v);} catch(Exception e) {throw new IllegalStateException(e);}
    }
    private <T> T decode(String v,Class<T> type) {
        try {return json.readValue(v,type);} catch(Exception e) {throw new IllegalStateException(e);}
    }

    @PostMapping("/sessions")
    Map<String,UUID> create(@RequestHeader("Authorization") String auth) {
        var id=UUID.randomUUID();
        db.sql("INSERT INTO conversation(id,owner_hash,state_json) VALUES (?,?,?)")
                .params(id,owner(auth),encode(ConversationState.initial())).update();
        return Map.of("sessionId",id);
    }

    @GetMapping("/sessions/{id}/turns")
    List<Turn> history(@PathVariable UUID id,@RequestHeader("Authorization") String auth) {
        owned(id,auth,false);
        return db.sql("SELECT evidence FROM conversation_turn WHERE session_id=? ORDER BY revision")
                .param(id).query(String.class).list().stream().map(v->decode(v,Turn.class)).toList();
    }

    @Transactional
    @PostMapping("/sessions/{id}/turns")
    public Turn turn(@PathVariable UUID id,@RequestHeader("Authorization") String auth,@Valid @RequestBody Input input) {
        // 锁住当前用户的会话行，先识别重放，再检查版本。开发版在下游查询期间也持锁。
        var session=owned(id,auth,true);
        var cmd=Command.parse(input.text());
        var previous=db.sql("SELECT evidence FROM conversation_turn WHERE session_id=? AND request_id=?")
                .params(id,input.requestId()).query(String.class).optional();
        if(previous.isPresent()) {
            var saved=decode(previous.get(),Turn.class);
            if(saved.command()!=cmd || saved.revision()!=input.revision()+1) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return saved;
        }
        if(session.revision()!=input.revision()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var fault=input.fault()==null ? Fault.NONE : input.fault();
        if(fault!=Fault.NONE && !allowFaults) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return SpanRecorder.session(id,session.revision()+1,()->execute(session,cmd,input.requestId(),fault));
    }

    private Turn execute(Session session, Command cmd, UUID requestId, Fault fault) {
        var before=decode(session.stateJson(),ConversationState.class);
        int n=session.revision()+1;
        var after=observe("context.assemble",()->before.apply(cmd,n));
        var message=UUID.randomUUID();
        var root=Span.current().setAttribute("app.message_id",message.toString()).setAttribute("app.command",cmd.name());
        var ctx=root.getSpanContext();
        // route 保存主控交接参数，query 保存子查询实际参数。分别记录才能定位丢参发生在哪一层。
        var route=observe("agent.route",()->{
            var args=new TreeMap<String,String>();
            args.put("activity",after.activity().name());
            args.put("region",after.region().name());
            args.put("platform",(fault==Fault.ROUTER ? before : after).platform().name());
            args.put("metric",after.metric().name());
            args.put("currency",after.currency().toString());
            args.put("day",after.day().toString());
            args.put("zone",after.zone().toString());
            recordArguments(args);
            return Map.copyOf(args);
        });
        var query=observe("agent.query",()->{
            var args=new TreeMap<>(route);
            if(fault==Fault.CHILD) args.put("platform",before.platform().name());
            if(fault==Fault.UTC_GROSS) {args.put("zone","UTC"); args.put("metric","GROSS");}
            recordArguments(args);
            return Map.copyOf(args);
        });
        String answer=cmd==Command.PROPOSE ? "proposed" : observe("execute_tool marketing.query",()->invoke(query));
        var turn=new Turn(session.id(),n,message,ctx.isValid()?ctx.getTraceId():null,ctx.getSpanId(),cmd,
                before,after,route,query,answer,"ledger-v1",build);
        observe("message.persist",()->{
            store.save(new EvidenceStore.Message(message,UUID.randomUUID(),turn.traceId(),"completed","ledger-v1"));
            db.sql("INSERT INTO conversation_turn VALUES (?,?,?,?,?,?)")
                    .params(session.id(),n,message,requestId,cmd.name(),encode(turn)).update();
            db.sql("UPDATE conversation SET revision=?,state_json=? WHERE id=?")
                    .params(n,encode(after),session.id()).update();
            return message;
        });
        metrics.counter("agent.session.turns","outcome",query.equals(route) && query.get("platform").equals(after.platform().name())
                ?"consistent":"drift").increment();
        return turn;
    }
    private void recordArguments(Map<String,String> args) {
        args.forEach((key,value)->Span.current().setAttribute("app.query."+key,value));
    }
    private String invoke(Map<String,String> query) {
        if(toolKey.length()<32) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        Span.current().setAttribute("gen_ai.operation.name","execute_tool").setAttribute("gen_ai.tool.name","marketing.query");
        var request=HttpRequest.newBuilder(URI.create(endpoint+"/internal/query")).timeout(Duration.ofSeconds(16))
                .header("Authorization","Bearer "+toolKey).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(encode(query))).build();
        try {
            var result=http.send(request,HttpResponse.BodyHandlers.ofString());
            if(result.statusCode()==200 && result.body().matches("-?[0-9]+[.][0-9]{2}")) return result.body();
            Span.current().setAttribute("app.tool.status",(long) result.statusCode());
        } catch(InterruptedException ex) {Thread.currentThread().interrupt();}
        catch(java.io.IOException ex) {throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);}
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }

    private Turn byMessage(UUID message,String auth) {
        return db.sql("""
                SELECT t.evidence FROM conversation_turn t JOIN conversation c ON c.id=t.session_id
                WHERE t.message_id=? AND c.owner_hash=?
                """).params(message,owner(auth)).query(String.class).optional().map(v->decode(v,Turn.class))
                .orElseThrow(ConversationApi::missing);
    }

    @GetMapping("/messages/{message}/feedback")
    List<Event> events(@PathVariable UUID message,@RequestHeader("Authorization") String auth) {
        byMessage(message,auth);
        return db.sql("SELECT event_id,vote,reason,message_id FROM feedback_event WHERE message_id=? ORDER BY ordinal DESC")
                .param(message).query(Event.class).list();
    }

    @Transactional
    @PostMapping("/messages/{message}/feedback")
    public Event feedback(@PathVariable UUID message,@RequestHeader("Authorization") String auth,@Valid @RequestBody Feedback f) {
        // 客户端只提交消息 ID。由服务端提取原始 Trace，防止把评分写到其他人的会话。
        var turn=byMessage(message,auth);
        owned(turn.sessionId(),auth,true);
        if(f.vote()!=1 && f.vote()!=-1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var event=new Event(f.eventId(),f.vote(),f.reason().name(),message);
        var old=db.sql("SELECT event_id,vote,reason,message_id FROM feedback_event WHERE event_id=?")
                .param(f.eventId()).query(Event.class).optional();
        if(old.isPresent()) {
            if(!old.get().equals(event)) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return event;
        }
        // 此插入与 outbox 同事务。远端不可用时，评分任务仍可由独立工作进程重试。
        db.sql("INSERT INTO feedback_event(event_id,message_id,vote,reason,note) VALUES (?,?,?,?,?)")
                .params(f.eventId(),message,f.vote(),f.reason().name(),f.note()).update();
        db.sql("INSERT INTO score_outbox(event_id,trace_id) VALUES (?,?)").params(f.eventId(),turn.traceId()).update();
        metrics.counter("agent.feedback","vote",f.vote()==1?"positive":"negative").increment();
        return event;
    }

    @GetMapping("/feedback/{event}/candidate")
    Map<String,Object> candidate(@PathVariable UUID event,@RequestHeader("Authorization") String auth) {
        // 只有点踩才能生成待审样本，截断到被投诉轮次，避免把后续纠正信息泄漏给回放。
        var message=db.sql("SELECT message_id FROM feedback_event WHERE event_id=? AND vote=-1")
                .param(event).query(UUID.class).optional().orElseThrow(ConversationApi::missing);
        var turn=byMessage(message,auth);
        return Map.of("review","pending","eventId",event,"expected",turn.after(),"source",turn,
                "turns",history(turn.sessionId(),auth).subList(0,turn.revision()),"model","deterministic-query-v1");
    }
}
