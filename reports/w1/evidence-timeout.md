# 合成请求证据 · timeout

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 无完整输出

HTTP 504，消息 d00cbe3f-b50c-4de6-9e45-133e7d540d95，Trace `12c3bb9c64cfd7a12251331ae8cfc10b`

模型超时，调用失败。

- retrieval.search 3df623f45afc3c8f 父 2c6511801ccdc79a UNSET 194 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.hit_count=1, app.retrieval.chunk_ids=[P1/v2#1], app.retrieval.scores=[1.0]}, capacity=128, totalAddedValues=4}`
- llm.chat d40882937e10bd18 父 2c6511801ccdc79a ERROR 224 µs `AttributesMap{data={app.attempt=1, gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, error.type=dev.opscopilot.agent.ModelPort$Timeout, langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=6}`
- message.persist 942b2b0d647c8a2c 父 2c6511801ccdc79a UNSET 248 µs `AttributesMap{data={app.message_id=d00cbe3f-b50c-4de6-9e45-133e7d540d95}, capacity=128, totalAddedValues=1}`
- agent.request 2c6511801ccdc79a 父 0000000000000000 ERROR 818 µs `AttributesMap{data={app.run_id=4354fd22-a51e-4906-80f5-7cb415924e3f, app.outcome=timeout, error.type=dev.opscopilot.agent.ModelPort$Timeout, app.message_id=d00cbe3f-b50c-4de6-9e45-133e7d540d95}, capacity=128, totalAddedValues=4}`
