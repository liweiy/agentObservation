"""用正在运行的 demo 服务创建一段新会话。令牌只发给回环地址。"""
import json
import os
import uuid
from urllib.request import Request, urlopen

base = 'http://127.0.0.1:' + str(int(os.getenv('AGENT_PORT', '19080'))) + '/v1'
headers = {'Authorization': 'Bearer ' + os.environ['SESSION_TOKEN'], 'Content-Type': 'application/json'}

def send(path, data=None):
    req = Request(base + path, None if data is None else json.dumps(data).encode(), headers)
    with urlopen(req, timeout=30) as response:
        return json.load(response)

session = send('/sessions', {})['sessionId']
print('Session', session)
path = '/sessions/' + session + '/turns'
for n, (text, amount) in enumerate(zip(['实收', '换双11', '只看华南', '只看iOS'],
                                       ['12.35', '175.00', '120.00', '80.00'])):
    row = send(path, {'requestId': str(uuid.uuid4()), 'text': text, 'revision': n})
    print(n + 1, text, row['answer'], row['traceId'])
    if row['answer'] != amount or not row['traceId']:
        raise SystemExit('检查金额、Java Agent 和营销服务版本')
if len({t['traceId'] for t in send(path)}) != 4:
    raise SystemExit('会话没有四条独立 Trace')
event = send('/messages/' + row['messageId'] + '/feedback',
             {'eventId': str(uuid.uuid4()), 'vote': 1, 'reason': 'HELPFUL'})
print('Feedback event', event['eventId'], '— 已写入应用库，评分稍后由 obs-control 投递')
