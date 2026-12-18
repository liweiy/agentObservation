"""Local integration harness. Only synthetic questions and loopback endpoints."""
import json, math, time, uuid
from decimal import Decimal
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError

out = Path('reports/w2')
base = 'http://127.0.0.1:18988'
lf = 'http://127.0.0.1:13000'
experiment = 'w2-' + uuid.uuid4().hex[:12]
auth = next(line.split('=',1)[1].strip("'") for line in Path('deploy/local/.env').read_text().splitlines()
            if line.startswith('LF_AUTH='))

def get(url, headers=None):
    with urlopen(Request(url,headers=headers or {}),timeout=30) as response:
        return json.load(response)

def ask(question, arm, index, scenario):
    body = dict(text=question,scenario=scenario,experiment=dict(id=experiment,arm=arm,sample=f's{index:02}'))
    try:
        response = urlopen(Request(base+'/chat',json.dumps(body).encode(),{'Content-Type':'application/json'}),timeout=30)
    except HTTPError as err:
        if err.code != 504 or scenario != 'MODEL_TIMEOUT':
            raise
        response = err
    return json.load(response)

cases = []
for product, answer in [('标准版','7 天内。[P1/v2#1]'),('专业版','30 天内。[P2/v1#1]')]:
    for suffix in ['退款期','能退款几天？','退款政策','退款最晚哪天','退款期限是14天吗','可以退款吗','退款规则','退款有时间限制吗']:
        cases.append((product+suffix,answer,'NORMAL'))
cases += [(q,'暂无有效依据','EMPTY_EVIDENCE') for q in ['旗舰版退款','试用版退款','定制版退款','海外版退款']]
extras = ['INVALID_JSON_RETRY','REPEAT_SEARCH','MODEL_TIMEOUT','SLOW']
import sys
checkpoint=Path("code/target/w2-replay.json")
if '--resume' in sys.argv:
    experiment,stored,rows=json.loads(checkpoint.read_text())
    answers={(i,k):v for i,k,v in stored}
else:
    answers = {}
    for i,(q,expected,scenario) in enumerate(cases,1):
        for arm in ('AB' if i%2 else 'BA'):
            answers[i,arm] = ask(q,arm,i,scenario)
    for i,scenario in enumerate(extras,21):
        arm = 'B' if i == 21 else 'A'
        answers[i,arm] = ask('标准版退款期',arm,i,scenario)
    rows = {r['traceId']:r['summary'] for r in get(base+'/v1/runs?experiment_id='+experiment)}
    assert len(rows)==len(answers)==44
    for flag in ['timeout','zero_hits','repeat_search','retry','high_cost','slow_low_tokens','unknown_cost']:
        pair = 'arm=B&prompt_version=v2' if flag in ('retry','high_cost') else 'arm=A&prompt_version=v1'
        assert get(base+'/v1/runs?model=demo-stub&'+pair+'&flag='+flag),flag
    checkpoint.write_text(json.dumps([experiment,[[i,k,v] for (i,k),v in answers.items()],rows]))
    time.sleep(15)

def summary(i, arm):
    return rows[answers[i,arm]['traceId']]

def link(i, arm):
    tid = answers[i,arm]['traceId']
    return f'[{tid[:9]}](http://localhost:13000/project/agent-w1/traces/{tid})'

def cost(row):
    return sum(Decimal(str(s['cost'])) for s in row['stages'] if s['name']=='llm.chat')

def pct(values, p):
    return sorted(values)[math.ceil(p*len(values))-1]

def config(row):
    return {k:v for k,v in row['metadata'].items() if k not in ('run_id','arm','prompt_version','prompt_hash')}

# 远端异步入库，尚未出现的 Trace 继续轮询。断点回查不生成新请求。
pending = set(rows)
deadline = time.monotonic()+360
while pending and time.monotonic()<deadline:
    time.sleep(3)
    for tid in list(pending):
        try:
            trace = get(lf+'/api/public/traces/'+tid,{'Authorization':auth})
        except HTTPError as err:
            if err.code in (404,429,500,502,503,504): continue
            raise
        except TimeoutError: continue
        row = rows[tid]
        spans = {s['id']:s for s in trace['observations']}
        if not all(s['spanId'] in spans for s in row['stages'] if s['name']!='context.assemble'): continue
        meta = trace['metadata']
        if meta.get('experiment_id') != experiment:
            print('Trace metadata keys',list(meta),[(s['name'],list(s['metadata'])) for s in spans.values() if s['name']=='agent.request'],flush=True)
            raise ValueError('metadata missing')
        assert all(meta[k]==row['metadata'][k] for k in ('arm','prompt_version','prompt_hash','model','sample_id'))
        assert row['elapsedUs']==row['gapUs']+sum(s['us'] for s in row['stages'])
        assert row['gapUs']>=0
        pending.remove(tid)
    print('Langfuse verified',len(rows)-len(pending),flush=True)
assert not pending,pending
report = ['# 提示词对照实验',f'实验 {experiment}，模型 demo-stub，44 条 Trace 已按业务 Span ID 与版本元数据回查。见 [预注册规则](plan.md)。',
          '样本 | 问题 | A 结果 | B 结果 | 判断 | A Trace | B Trace\n---|---|---|---|---|---|---']
scores = {'A':0,'B':0}
loss = 0
for i,(q,expected,scenario) in enumerate(cases,1):
    a,b = [summary(i,k) for k in 'AB']
    assert config(a)==config(b) and a['metadata']['prompt_hash']!=b['metadata']['prompt_hash']
    assert all(answers[i,k]['status'] not in ('failed','timeout') for k in 'AB')
    x,y = [answers[i,k]['answer'] for k in 'AB']
    scores['A']+=x==expected
    scores['B']+=y==expected
    delta = int(y==expected)-int(x==expected)
    loss+=delta<0
    report[-1]+=f"\ns{i:02}|{q}|{x}|{y}|{['不变','改善','退化'][delta]}|{link(i,'A')}|{link(i,'B')}"
stats={}
for arm in 'AB':
    group=[summary(i,arm) for i in range(1,21)]
    amounts=sum(map(cost,group))
    times=[r['elapsedUs'] for r in group]
    stats[arm]=(amounts,pct(times,.95))
    report.append(f"{arm} 通过 {scores[arm]}/20，已知成本 {amounts:f} USD，用量覆盖 20/20，总耗时 P50/P95 为 {pct(times,.5)}/{pct(times,.95)} µs，提示词 SHA-256 为 {group[0]['metadata']['prompt_hash']}。")
    for name in ['retrieval.search','context.assemble','llm.chat','message.persist']:
        values=[s['us'] for r in group for s in r['stages'] if s['name']==name]
        report.append(f"{name} P50/P95 为 {pct(values,.5)}/{pct(values,.95)} µs。")
keep=scores['B']-scores['A']>=2 and not loss and stats['B'][0]<=stats['A'][0]*Decimal('1.5') and stats['B'][1]<=max(50000,2*stats['A'][1])
report.append(('保留 B 作为演示候选。' if keep else '撤销 B。')+'默认 v1 不变。桩按指令模拟引用与拒答，结论仅适用于合成夹具，不证明真实模型收益。')
row=summary(1,'A')
report.append('s01 A 分解（µs） '+ ' + '.join(f"{s['name']} {s['us']}" for s in row['stages'])+f" + 间隙 {row['gapUs']} = {row['elapsedUs']}，首次完整输出 {row['firstOutputUs']}。")
(out/'prompt-experiment.md').write_text('\n\n'.join(report)+'\n')
repeat=['# 重复与异常调用','首次失败也入账。第一次调用和重复调用均列出，重复部分是相对单次执行的增量，不能直接认定为可节省金额。']
for i,scenario in enumerate(extras,21):
    arm = 'B' if i == 21 else 'A'
    row=summary(i,arm)
    repeat.append(f"## {scenario} {link(i,arm)}\n\n{row['flags']}")
    for s in row['stages']:
        if s['fingerprint']:
            usage='无模型调用' if s['name']!='llm.chat' else ('用量与成本未知' if s['cost'] is None else f"输入 {s['input']} 输出 {s['output']}，USD {s['cost']}")
            repeat.append(f"- {s['name']} {s['spanId']} {'增量' if s['duplicate'] else '首次'} {s['us']} µs，{usage}，指纹 {s['fingerprint']}")
(out/'repeated-calls.md').write_text('\n\n'.join(repeat)+'\n')
(out/'ledger.json').write_text(json.dumps(rows,indent=2,ensure_ascii=False)+'\n')
