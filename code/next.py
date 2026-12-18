"""Local synthetic integration fixtures. No external model or production data."""
import concurrent.futures as cf
import json,os,time,uuid,urllib.request,urllib.error,hashlib
from pathlib import Path
app='http://127.0.0.1:19080/v1'
marketing='http://127.0.0.1:19083/internal/grants'
lf='http://127.0.0.1:13000/api/public'
auth=next(x.split('=',1)[1].strip("'") for x in Path('deploy/local/.env').read_text().splitlines() if x.startswith('LF_AUTH='))
user,other,op,approver=['Bearer '+os.environ[k] for k in ('USER_ONE','USER_TWO','OPERATOR','APPROVER')]
def uid(): return str(uuid.uuid4())
def call(url,key=user,data=None,status=200):
    req=urllib.request.Request(url,None if data is None else json.dumps(data).encode(),
                               {'Authorization':key,'Content-Type':'application/json'})
    try:
        with urllib.request.urlopen(req,timeout=25) as response:
            assert response.status==status,(status,response.status)
            return json.load(response)
    except urllib.error.HTTPError as e:
        if e.code==status: return
        if e.code != 404: print('Failed',url,e.code)
        raise
def session(key=user):
    return call(app+'/sessions',key,{})['sessionId']
def turn(s,n,text,key=user,fault='NONE'):
    return call(f'{app}/sessions/{s}/turns',key,dict(revision=n,text=text,requestId=uid(),fault=fault))
def flow(fault='NONE',key=user,platform='iOS'):
    sid=session(key)
    return [turn(sid,n,q,key,fault if n==3 else 'NONE') for n,q in enumerate(['实收','换双11','只看华南','只看'+platform])]
def save(name,data):
    Path('reports/'+name).write_text(data+'\n')
def link(t): return '[Trace](http://localhost:13000/project/agent-w1/traces/'+t['traceId']+')'
# 相同指令只改变故障位置。第四轮金额相同也可能来自不同的参数丢失点。
good=flow()
print('four turns', [t['answer'] for t in good])
assert [t['answer'] for t in good]==['12.35','175.00','120.00','80.00']
assert len({t['traceId'] for t in good})==4
sid=good[0]['sessionId']
call(f'{app}/sessions/{sid}/turns',other,status=404)
call(f'{app}/sessions/{sid}/turns',user,dict(revision=0,text='查询',requestId=uid()),409)
bad=flow('ROUTER')
child=flow('CHILD')
incident=flow('UTC_GROSS')
assert bad[-1]['answer']==child[-1]['answer']=='120.00'
assert incident[-1]['answer']=='50.00'
def feedback(t,reason):
    endpoint=app+'/messages/'+t['messageId']+'/feedback'
    item=dict(eventId=uid(),vote=-1,reason=reason,note='synthetic-review-only')
    call(endpoint,other,item,404)
    assert call(endpoint,user,item)==call(endpoint,user,item)
    assert len(call(endpoint))==1
    sample=call(app+'/feedback/'+item['eventId']+'/candidate')
    assert sample['turns'][-1]==t and sample['review']=='pending'
    return sample
candidate=feedback(bad[-1],'WRONG_PLATFORM')
ticket=feedback(incident[-1],'WRONG_METRIC')
print('feedback',candidate['eventId'])
with cf.ThreadPoolExecutor(3) as pool:
    tasks=[pool.submit(flow,'NONE',k,p) for k,p in [(user,'iOS'),(user,'Android'),(other,'iOS')]]
    runs=[job.result() for job in tasks]
assert len({r[0]['sessionId'] for r in runs})==3
for run,key,amount in zip(runs,[user,user,other],['80.00','40.00','80.00']):
    assert run[-1]['answer']==amount
    assert call(app+'/sessions/'+run[0]['sessionId']+'/turns',key)==run
save('w3/cross-session-isolation.md','# 并发隔离\n\n同账号两个会话和另一账号会话并行执行。分别回查四轮完整记录，跨账号读取和反馈均返回 404，过期 revision 返回 409。\n\n'+'\n'.join('- '+r[0]['sessionId']+' '+r[-1]['answer']+' '+link(r[-1]) for r in runs))
plan=call(marketing,op,dict(quantity=3,ttlSeconds=120))
path=marketing+'/'+plan['changeId']+'/'
body={'planHash':plan['planHash']}
call(path+'execute',op,body,409)
call(path+'approve',op,body,403)
call(path+'approve',approver,body)
call(path+'execute',op,{'planHash':'changed'},409)
call(path+'execute',op,body)
assert call(path+'execute',op,body)['duplicate']
result=call(path+'reconcile',op,body)
assert result['quantity']==3 and len(result['audit'])==4 and result['state']=='reconciled'
expired=call(marketing,op,dict(quantity=1,ttlSeconds=1))
time.sleep(1.1)
call(marketing+'/'+expired['changeId']+'/approve',approver,{'planHash':expired['planHash']},409)
save('w8/incident.md','# 口径与时区回归\n\n合成事件 '+ticket['eventId']+'，会话 '+ticket['source']['sessionId']+'。第四轮实际 UTC 毛收 50，预期上海实收 80。'+link(incident[-1])+' → 关闭注入后 '+link(good[-1])+'。演练不代表线上事故。\n\n沙箱计划 '+plan['changeId']+'，3 笔已核对。越权、过期、篡改、未审批和重复执行已覆盖。\n\n'+'\n'.join('- '+a for a in result['audit']))
save('w3/candidate.json',json.dumps(candidate,ensure_ascii=False,indent=2))
save('w4/source.json',json.dumps([good,bad,child,incident],ensure_ascii=False,indent=2))
print('sandbox OK')
def poll(path,check):
    for _ in range(50):
        try:
            value=call(lf+path,auth)
            if check(value): return value
        except urllib.error.HTTPError as e:
            if e.code not in (404,429,500,502,503,504):raise
        except TimeoutError:pass
        time.sleep(3)
    raise RuntimeError(path)
time.sleep(12)
for t in good:
    trace=poll('/traces/'+t['traceId'],lambda v:len(v['observations'])>=5)
    print('session',trace.get('sessionId'),sid)
    assert trace['sessionId']==sid
for sample in (candidate,ticket):
    score=poll('/scores/'+sample['eventId'],lambda v:v.get('traceId')==sample['source']['traceId'])
    assert score['value']==-1
    print('score',score['id'])
save('w3/session-replay.md','# 四轮回放\n\n[会话](http://localhost:13000/project/agent-w1/sessions/'+sid+')，Langfuse 已逐轮核对。\n\n轮 | 指令 | 正常 | 路由故障 | 子 Agent 故障\n---|---|---|---|---\n'+'\n'.join(f"{i+1}|{a['command']}|{a['answer']} {link(a)}|{b['answer']} {link(b)}|{c['answer']} {link(c)}" for i,(a,b,c) in enumerate(zip(good,bad,child)))+'\n\n第四轮 platform 首次分歧。路由故障在 route 已为 ALL，子 Agent 故障在 query 才丢失 IOS。Score '+candidate['eventId']+' 已回查。')
