# 合成请求证据 · retry

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 7 天内。

HTTP 200，消息 f3cdc6e7-b167-48e7-85dc-cf92e3ba7947，Trace `f3953ee8ac202b5f60d6b784e6cc27f2`

首次结构校验失败，重试成功。

- retrieval.search 04fb9c9d08a06d72 父 6d5445cfa9f458f2 UNSET 204 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.hit_count=1, app.retrieval.chunk_ids=[P1/v2#1], app.retrieval.scores=[1.0]}, capacity=128, totalAddedValues=4}`
- llm.chat 5665950387589ba9 父 6d5445cfa9f458f2 ERROR 50 µs `AttributesMap{data={app.attempt=1, gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, error.type=dev.opscopilot.agent.ModelPort$InvalidResponse, langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=6}`
- llm.chat 1ebad7927ebebc7a 父 6d5445cfa9f458f2 UNSET 14 µs `AttributesMap{data={app.attempt=2, gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, gen_ai.response.model=demo-stub, gen_ai.usage.input_tokens=24, gen_ai.usage.output_tokens=5, gen_ai.response.finish_reasons=[stop], langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=9}`
- message.persist 2e89cd1ea0ce149f 父 6d5445cfa9f458f2 UNSET 319 µs `AttributesMap{data={app.message_id=f3cdc6e7-b167-48e7-85dc-cf92e3ba7947}, capacity=128, totalAddedValues=1}`
- agent.request 6d5445cfa9f458f2 父 0000000000000000 UNSET 723 µs `AttributesMap{data={app.run_id=2882c0a9-cbb6-486a-8fcb-6de23c22c493, app.outcome=completed, app.message_id=f3cdc6e7-b167-48e7-85dc-cf92e3ba7947}, capacity=128, totalAddedValues=3}`
