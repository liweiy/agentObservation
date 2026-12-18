"""Create a new immutable synthetic snapshot. No feedback text is imported."""
import hashlib,json,sys
from pathlib import Path
# 只冻结合成结构字段。待审反馈和用户备注不属于入库输入。
source=json.loads(Path('reports/w4/source.json').read_text())
samples=[]
for group in source:
    t=group[-1]
    assert t['fixture']=='ledger-v1'
    expected={k:t['after'][k] for k in t['query']}
    expected['zone']='Asia/Shanghai'
    expected['metric']='NET'
    cause='router' if t['route']['platform']!='IOS' else 'child' if t['query']['platform']!='IOS' else 'metric-zone' if t['query']['zone']=='UTC' else 'normal'
    samples.append(dict(id='case-'+str(len(samples)+1),kind=cause,expected=expected,amount='80.00',
                        sourceTrace=t['traceId'],sourceSpan=t['spanId'],observed=t['query'],observedAmount=t['answer']))
for day in ('2026-11-10','2026-11-11','2026-11-12'):
    for zone in ('Asia/Shanghai','UTC'):
        for metric in ('NET','GROSS'):
            for platform in ('IOS','ANDROID','ALL'):
                amount=0
                if day=='2026-11-11' and platform!='IOS': amount+=40
                if platform!='ANDROID':
                    if zone=='UTC' and day=='2026-11-10': amount+=100
                    if day=='2026-11-11': amount+=(100 if zone!='UTC' else 50)-(20 if metric=='NET' else 0)
                    if zone!='UTC' and day=='2026-11-12': amount+=50
                q=dict(activity='D11',region='SOUTH',currency='CNY',day=day,zone=zone,metric=metric,platform=platform)
                samples.append(dict(id='case-'+str(len(samples)+1),kind='boundary',expected=q,amount=f'{amount}.00'))
blob=json.dumps(dict(version=1,fixture='ledger-v1',samples=samples),sort_keys=True,indent=2)+'\n'
path=Path('code/fixtures')/(hashlib.sha256(blob.encode()).hexdigest()+'.json')
if not path.exists():path.write_text(blob)
print(path)
