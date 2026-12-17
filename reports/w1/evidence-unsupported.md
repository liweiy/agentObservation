# 合成请求证据 · unsupported

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 14 天内。

HTTP 200，消息 462d4c49-7eed-45be-834f-abaad138e9a5，Trace `32fc8488a2410e384e0a1b322e9c0166`

检索零命中，模型成功生成内容，存在无依据作答风险。

- retrieval.search 9fb64afd33a423cb 父 90fd5b47a05a44f6 UNSET 259 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.scores=[], app.retrieval.chunk_ids=[], app.retrieval.hit_count=0}, capacity=128, totalAddedValues=4}`
- llm.chat bc16c5d24a6be0aa 父 90fd5b47a05a44f6 UNSET 22 µs `AttributesMap{data={gen_ai.request.model=demo-stub, gen_ai.response.model=demo-stub, gen_ai.request.temperature=0.0, gen_ai.response.finish_reasons=[stop], app.attempt=1, langfuse.observation.type=generation, gen_ai.operation.name=chat, gen_ai.usage.input_tokens=24, gen_ai.usage.output_tokens=5}, capacity=128, totalAddedValues=9}`
- message.persist 33d78dded3f0a62a 父 90fd5b47a05a44f6 UNSET 288 µs `AttributesMap{data={app.message_id=462d4c49-7eed-45be-834f-abaad138e9a5}, capacity=128, totalAddedValues=1}`
- agent.request 90fd5b47a05a44f6 父 0000000000000000 UNSET 714 µs `AttributesMap{data={app.run_id=da43570d-054e-4357-bd24-a6f659558c0a, app.outcome=unsupported, app.message_id=462d4c49-7eed-45be-834f-abaad138e9a5}, capacity=128, totalAddedValues=3}`
