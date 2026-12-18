"""Validate a recorded synthetic trace on both backends."""
import base64,json,time,urllib.request,urllib.error
from pathlib import Path
t=json.loads(Path('reports/w4/source.json').read_text())[0][-1]
tid=t['traceId']
auth=next(x.split('=',1)[1].strip("'") for x in Path('deploy/local/.env').read_text().splitlines() if x.startswith('LF_AUTH='))
def fetch(url,headers):
    for _ in range(12):
        try:
            with urllib.request.urlopen(urllib.request.Request(url,headers=headers),timeout=15) as r:
                return json.load(r)
        except (urllib.error.HTTPError,TimeoutError):
            time.sleep(3)
    raise RuntimeError(url)
lf=fetch('http://127.0.0.1:13000/api/public/traces/'+tid,{'Authorization':auth})
tempo=fetch('http://127.0.0.1:13200/api/traces/'+tid,{'Accept':'application/json'})
# 两个后端可能使用不同 ID 编码。统一为十六进制后按 ID 对照，不依赖返回顺序。
observations={s['id']:s for s in lf['observations']}
rows=[]
def hexid(value):
    return base64.b64decode(value).hex() if len(value) not in (16,32) else value
for batch in tempo['batches']:
    service=next(a['value']['stringValue'] for a in batch['resource']['attributes'] if a['key']=='service.name')
    for scope in batch['scopeSpans']:
        for span in scope['spans']:
            assert hexid(span['traceId'])==tid
            sid=hexid(span['spanId'])
            parent=hexid(span.get('parentSpanId',''))
            assert (observations[sid].get('parentObservationId') or '')==parent
            rows.append((service,span['name'],sid,parent))
assert {'agent-app','marketing-service'}=={s[0] for s in rows}
assert set(observations)=={s[2] for s in rows}
assert any(s[0]=='marketing-service' and s[3] in {p[2] for p in rows if p[0]=='agent-app'} for s in rows)
assert 'synthetic-review-only' not in json.dumps([tempo,lf])
Path('reports/w6/dual.md').write_text('# 跨服务验证\n\n[Langfuse](http://localhost:13000/project/agent-w1/traces/'+tid+') · [Tempo](http://127.0.0.1:13200/api/traces/'+tid+')\n\n两端 Trace 与 Span ID 集合、父级一致。服务名来自 Tempo Resource。\n\n服务 | Span | ID | 父级\n---|---|---|---\n'+'\n'.join('|'.join(row) for row in rows)+'\n')
print('dual OK',tid,len(rows))
