# 合成请求证据 · normal

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 7 天内。

HTTP 200，消息 28037ad0-39ce-4f56-9ef3-ff7bd2e2015c，Trace `45bb49d501ccda3da3adcacf921def0f`

命中有效版本，模型正常返回。

- retrieval.search ad498cb84613e64c 父 46826a234192192a UNSET 238 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.hit_count=1, app.retrieval.chunk_ids=[P1/v2#1], app.retrieval.scores=[1.0]}, capacity=128, totalAddedValues=4}`
- llm.chat dd6637a33140bd41 父 46826a234192192a UNSET 23 µs `AttributesMap{data={app.attempt=1, gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, gen_ai.response.model=demo-stub, gen_ai.usage.input_tokens=24, gen_ai.usage.output_tokens=5, gen_ai.response.finish_reasons=[stop], langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=9}`
- message.persist c14770404f558866 父 46826a234192192a UNSET 277 µs `AttributesMap{data={app.message_id=28037ad0-39ce-4f56-9ef3-ff7bd2e2015c}, capacity=128, totalAddedValues=1}`
- agent.request 46826a234192192a 父 0000000000000000 UNSET 699 µs `AttributesMap{data={app.run_id=9b3d6139-a58c-4a8a-ad3c-6307a9268b9c, app.outcome=completed, app.message_id=28037ad0-39ce-4f56-9ef3-ff7bd2e2015c}, capacity=128, totalAddedValues=3}`
