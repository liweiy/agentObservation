package dev.opscopilot.marketing;

import io.opentelemetry.api.trace.Span;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.*;
import java.time.*;
import java.util.*;

/** 模拟发放状态机。操作与审批使用不同密钥，变更由 changeId 关联，每一步各自提交并写审计记录。 */
@RestController
@Profile("sandbox")
@RequestMapping("/internal/grants")
class GrantApi {
    record Plan(UUID changeId,String planHash,int quantity,OffsetDateTime expiry,String state) {}
    record Submit(int quantity,int ttlSeconds) {}
    private final JdbcClient db;
    private final String operator;
    private final String approver;
    GrantApi(JdbcClient db,@Value("${OPERATOR_TOKEN}") String operator,@Value("${APPROVER_TOKEN}") String approver) {
        if(operator.equals(approver)||operator.length()<32||approver.length()<32) throw new IllegalArgumentException("Distinct keys required");
        this.db=db;this.operator=operator;this.approver=approver;
    }
    private void check(String key,String auth) {
        if(!("Bearer "+key).equals(auth)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private void audit(UUID id,String action) {
        var ctx=Span.current().setAttribute("app.change_id",id.toString()).setAttribute("app.action",action).getSpanContext();
        db.sql("INSERT INTO change_audit(change_id,step,trace_id) VALUES (?,?,?)")
                .params(id,action,ctx.isValid()?ctx.getTraceId():null).update();
    }
    @Transactional
    @PostMapping
    public Plan submit(@RequestHeader("Authorization") String auth,@RequestBody Submit input) throws NoSuchAlgorithmException {
        check(operator,auth);
        if(input.quantity()<1||input.quantity()>100||input.ttlSeconds()<1||input.ttlSeconds()>600)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID id=UUID.randomUUID();
        var expiry=OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(input.ttlSeconds()).withNano(0);
        var hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                ("sandbox:"+id+":"+input.quantity()+":"+expiry).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        db.sql("INSERT INTO grant_plan VALUES (?,?,?,?,'pending')").params(id,hash,input.quantity(),expiry).update();
        audit(id,"impact");
        return new Plan(id,hash,input.quantity(),expiry,"pending");
    }
    @Transactional
    @PostMapping("/{id}/{action:approve|execute|reconcile}")
    public Map<String,Object> step(@RequestHeader("Authorization") String auth,@PathVariable UUID id,
                             @PathVariable String action,@RequestBody Map<String,String> body) {
        check(action.equals("approve")?approver:operator,auth);
        // 锁定计划再检查摘要、状态和过期时间，防止两个执行者并发插入账本。
        var p=db.sql("SELECT * FROM grant_plan WHERE change_id=? FOR UPDATE").param(id).query(Plan.class)
                .optional().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!p.planHash().equals(body.get("planHash"))) throw conflict();
        String state=p.state();
        if(action.equals("reconcile")) {
            if(!state.equals("executed")&&!state.equals("reconciled")) throw conflict();
            // 必须核对实际行数。只看到 executed 不能当作到账证明。
            int count=db.sql("SELECT COUNT(*) FROM grant_entry WHERE change_id=?").param(id).query(Integer.class).single();
            if(count!=p.quantity()) throw conflict();
            state="reconciled";
        } else if(action.equals("execute") && Set.of("executed","reconciled").contains(state)) {
            return Map.of("state",state,"duplicate",true);
        } else {
            if(!p.expiry().isAfter(OffsetDateTime.now())) throw conflict();
            if(action.equals("approve") && state.equals("pending")) state="approved";
            else if(action.equals("execute") && state.equals("approved")) {
                for(int i=1;i<=p.quantity();i++) db.sql("INSERT INTO grant_entry VALUES (?,?)").params(id,i).update();
                state="executed";
            } else throw conflict();
        }
        if(!state.equals(p.state())) {
            db.sql("UPDATE grant_plan SET state=? WHERE change_id=?").params(state,id).update();
            audit(id,action);
        }
        var traces=db.sql("SELECT step,trace_id FROM change_audit WHERE change_id=? ORDER BY recorded_at")
                .param(id).query((rs,n)->rs.getString(1)+"="+rs.getString(2)).list();
        return Map.of("state",state,"quantity",p.quantity(),"audit",traces);
    }
    private ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT);}
}
