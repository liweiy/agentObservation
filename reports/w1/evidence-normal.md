# 合成请求证据 · normal

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 7 天内。

HTTP 200，消息 9bd0c589-0920-4de2-b405-6c9be321114b，Trace `f4b0b29288abc5096f4e2c4e6dd50a49`

命中有效版本，模型正常返回。

- retrieval.search 139c39ff4e67baf3 父 09df3e452ffbd4b0 UNSET 246 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.scores=[1.0], app.retrieval.chunk_ids=[P1/v2#1], app.retrieval.hit_count=1}, capacity=128, totalAddedValues=4}`
- llm.chat bd073b989b634069 父 09df3e452ffbd4b0 UNSET 21 µs `AttributesMap{data={gen_ai.request.model=demo-stub, gen_ai.response.model=demo-stub, gen_ai.request.temperature=0.0, gen_ai.response.finish_reasons=[stop], app.attempt=1, langfuse.observation.type=generation, gen_ai.operation.name=chat, gen_ai.usage.input_tokens=24, gen_ai.usage.output_tokens=5}, capacity=128, totalAddedValues=9}`
- message.persist fb1db720d4fd727d 父 09df3e452ffbd4b0 UNSET 305 µs `AttributesMap{data={app.message_id=9bd0c589-0920-4de2-b405-6c9be321114b}, capacity=128, totalAddedValues=1}`
- agent.request 09df3e452ffbd4b0 父 0000000000000000 UNSET 729 µs `AttributesMap{data={app.run_id=3858eeec-8285-4be5-af2d-51e4e87c2a76, app.outcome=completed, app.message_id=9bd0c589-0920-4de2-b405-6c9be321114b}, capacity=128, totalAddedValues=3}`
