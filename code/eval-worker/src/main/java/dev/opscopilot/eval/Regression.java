package dev.opscopilot.eval;

import com.fasterxml.jackson.databind.*;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.*;

/** 确定性回归执行器。四个来源样本重放真实会话接口，边界样本直接调用营销查询。任何无效运行都不能放行。 */
public final class Regression {
    static final ObjectMapper JSON=new ObjectMapper();
    static final Set<String> KEYS=Set.of("metric","activity","region","platform","currency","day","zone");
    record Sample(String id,String kind,Map<String,String> expected,String amount,String sourceTrace,
                  String sourceSpan,Map<String,String> observed,String observedAmount) {}
    record Dataset(int version,String fixture,List<Sample> samples) {}
    record Verdict(boolean process,boolean result,String fields) {}
    record Score(int grade,String evidence) {}

    static Score judge(String output) throws Exception {
        var node=JSON.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(output);
        if(!node.isObject()||node.size()!=2||!node.path("grade").isInt()||node.path("grade").asInt()<0
                ||node.path("grade").asInt()>3||!node.path("evidence").isTextual()
                ||node.path("evidence").asText().isBlank()) throw new IllegalArgumentException("invalid judge");
        return JSON.treeToValue(node,Score.class);
    }

    static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    static Dataset load(Path file) throws Exception {
        // 快照文件名绑定内容摘要。更改样本需要新文件，不能就地覆盖旧基线。
        var bytes=Files.readAllBytes(file);
        if(!file.getFileName().toString().equals(hash(bytes)+".json")) throw new IllegalArgumentException("snapshot changed");
        var data=JSON.readValue(bytes,Dataset.class);
        if(data.version()!=1||!"ledger-v1".equals(data.fixture())||data.samples().size()<30)
            throw new IllegalArgumentException("dataset");
        var ids=new HashSet<String>();
        for(var s:data.samples()) {
            if(!s.id().matches("case-[0-9]+")|| !ids.add(s.id())||!s.expected().keySet().equals(KEYS)
                    ||!s.amount().matches("-?[0-9]+[.][0-9]{2}")||!s.expected().get("currency").equals("CNY"))
                throw new IllegalArgumentException("sample");
            java.time.LocalDate.parse(s.expected().get("day"));
            java.time.ZoneId.of(s.expected().get("zone"));
            if(!s.kind().equals("boundary") && (!s.sourceTrace().matches("[a-f0-9]{32}")
                    ||!s.sourceSpan().matches("[a-f0-9]{16}")||!s.observed().keySet().equals(KEYS)))
                throw new IllegalArgumentException("provenance");
        }
        return data;
    }

    static Verdict evaluate(Sample s,Map<String,String> query,String amount) {
        var mismatches=new TreeSet<String>();
        for(String k:KEYS) if(!Objects.equals(s.expected().get(k),query.get(k))) mismatches.add(k);
        return new Verdict(mismatches.isEmpty(),new BigDecimal(s.amount()).compareTo(new BigDecimal(amount))==0,
                String.join(",",mismatches));
    }

    static void oneChange(Map<String,String> a,Map<String,String> b) {
        if(!a.keySet().equals(b.keySet()) || !a.containsKey("mapping") ||
                a.get("mapping").equals(b.get("mapping")) ||
                a.keySet().stream().anyMatch(k->!k.equals("mapping")&&!Objects.equals(a.get(k),b.get(k))))
            throw new IllegalArgumentException("uncontrolled comparison");
    }

    record Actual(Map<String,String> query,String amount) {}

    static JsonNode post(HttpClient client, String path, Object input) throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:19080/v1/sessions"+path))
                .timeout(Duration.ofSeconds(25)).header("Content-Type","application/json")
                .header("Authorization","Bearer "+System.getenv("SESSION_TOKENS"))
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(input))).build();
        var response=client.send(request,HttpResponse.BodyHandlers.ofString());
        if(response.statusCode()!=200) throw new java.io.IOException("session status "+response.statusCode());
        return JSON.readTree(response.body());
    }

    static Actual replay(HttpClient client, boolean broken) throws Exception {
        var session=UUID.fromString(post(client,"",Map.of()).required("sessionId").asText());
        JsonNode last=null;
        int revision=0;
        for(String command:List.of("实收","换双11","只看华南","只看iOS")) {
            last=post(client,"/"+session+"/turns",Map.of("text",command,"requestId",UUID.randomUUID(),
                    "revision",revision,"fault",broken && revision==3?"UTC_GROSS":"NONE"));
            if(last.required("revision").asInt()!=++revision) throw new IllegalStateException("revision drift");
        }
        return new Actual(JSON.convertValue(last.required("query"),new com.fasterxml.jackson.core.type.TypeReference<>(){}),
                last.required("answer").asText());
    }

    static int run(Path file,Path dir,int budget,String mode) throws Exception {
        var dataset=load(file);
        var version=System.getenv().getOrDefault("BUILD_VERSION","local");
        var base=Map.of("fixture",dataset.fixture(),"build",version,"mapping","recorded");
        var candidate=Map.of("fixture",dataset.fixture(),"build",version,"mapping","typed");
        oneChange(base,candidate);
        if(!Set.of("fixed","broken","judge-failure").contains(mode)) throw new IllegalArgumentException("mode");
        // 缓存按快照、构建、模式与规则版本隔离。同一配置可从已经完成的样本继续。
        var run=hash((file.getFileName()+":"+version+":"+mode+":rules-v1").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Path cache=dir.resolve(run);
        Files.createDirectories(cache);
        var client=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(4)).build();
        int failures=0,used=0,improved=0;
        String state="pass";
        var lines=new ArrayList<>(List.of("# Regression · "+mode,"","Snapshot "+file.getFileName()+" / build "+version+" / rules-v1",
                "","ID | 来源 | 基线 | 候选 | 过程差异 | 结果 | 证据","---|---|---|---|---|---|---"));
        for(var sample:dataset.samples()) {
            Path checkpoint=cache.resolve(sample.id()+".txt");
            boolean broken=mode.equals("broken") && sample.kind().equals("metric-zone");

            if(used>=budget) {state="eval_failed";lines.add("\nBudget exhausted");break;}
            used++;
            Actual actual;
            if(Files.exists(checkpoint)) actual=JSON.readValue(Files.readAllBytes(checkpoint),Actual.class);
            else {
                // 历史来源样本必须经过 Agent 重新生成参数，不可直接发送期望值来验证 Agent。
                if(sample.sourceTrace()!=null) actual=replay(client,broken);
                else {
                var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:19083/internal/query"))
                        .timeout(Duration.ofSeconds(12)).header("Content-Type","application/json")
                        .header("Authorization","Bearer "+System.getenv("MARKETING_TOKEN"))
                        .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(sample.expected()))).build();
                var response=client.send(request,HttpResponse.BodyHandlers.ofString());
                if(response.statusCode()!=200) {state="eval_failed";break;}
                actual=new Actual(sample.expected(),response.body());
                }
                var tmp=Files.createTempFile(cache,"pending",".txt");
                Files.write(tmp,JSON.writeValueAsBytes(actual));
                // 成功写完后才原子发布，避免下次启动把中断写入当作完整结果。
                Files.move(tmp,checkpoint,StandardCopyOption.ATOMIC_MOVE);
            }
            String value=actual.amount();
            var v=evaluate(sample,actual.query(),value);
            var old=sample.observed()==null?v:evaluate(sample,sample.observed(),sample.observedAmount());
            boolean ok=v.process()&&v.result(),prior=old.process()&&old.result();
            if(!ok) failures++;
            if(ok&&!prior) improved++;
            String trace=sample.sourceTrace()==null?"fixture":"[Trace](http://localhost:13000/project/agent-w1/traces/"+sample.sourceTrace()+")";
            lines.add(String.join(" | ",sample.id(),sample.kind(),prior?"pass":"fail",ok?"pass":"fail",v.fields(),value,trace));
            if(mode.equals("judge-failure")) {
                try {judge("{}");} catch(IllegalArgumentException invalid) {state="eval_failed";break;}
            }
        }
        if(!state.equals("eval_failed")&&failures>0) state="regression";
        lines.add("\n"+state+" · checked "+used+"/"+dataset.samples().size()+" · improved "+improved+" · failures "+failures);
        Files.write(dir.resolve(mode+"-"+budget+".md"),lines);
        System.out.println(lines.getLast());
        return state.equals("pass")?0:state.equals("regression")?10:20;
    }
}
