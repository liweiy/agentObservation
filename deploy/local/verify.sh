#!/bin/sh
set -eu
cd "$(dirname "$0")"
out=$(mktemp)
trap 'rm -f "$out"' EXIT
W1_EXPORTERS=logging,otlp OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf \
  OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:14318 sh ../../code/smoke-w1.sh > "$out"
python3 - "$out" <<'PY'
import json,sys,time,urllib.request,urllib.error
from pathlib import Path
answer=json.loads(Path(sys.argv[1]).read_text().splitlines()[0])
trace=answer['traceId']
auth=next(line.split('=',1)[1].strip("'") for line in Path('.env').read_text().splitlines() if line.startswith('LF_AUTH='))
url='http://127.0.0.1:13000/api/public/traces/'+trace
req=urllib.request.Request(url,headers={'Authorization':auth})
print('Trace',trace,flush=True)
names=['agent.request','retrieval.search','llm.chat','message.persist']
for _ in range(60):
    try:
        with urllib.request.urlopen(req,timeout=5) as resp:
            data=json.load(resp)
        assert data['id']==trace
        spans=[s for s in data['observations'] if s['name'] in names]
        if len(spans)>=4:
            assert sorted(s['name'] for s in spans)==sorted(names)
            root=next(s for s in spans if s['name']==names[0])
            assert all(s['parentObservationId']==root['id'] for s in spans if s!=root)
            generation=next(s for s in spans if s['name']=='llm.chat')
            assert generation['type']=='GENERATION' and generation['model']=='demo-stub'
            assert generation['usageDetails']['input']==24 and generation['usageDetails']['output']==5
            for s in spans:
                print(s['name'],s['id'],s.get('type'),s.get('model'),s.get('usageDetails'))
            print('http://localhost:13000/project/agent-w1/traces/'+trace)
            break
    except urllib.error.HTTPError as err:
        if err.code!=404: raise
    time.sleep(2)
else: sys.exit('Langfuse did not return all four spans within 120 seconds')
PY
