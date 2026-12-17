# 合成请求证据 · timeout

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 无完整输出

HTTP 504，消息 887c784f-53a4-4751-9c5d-c1c7633c4d3c，Trace `d87a4990193b16fdf60a44620f06f33b`

模型超时，调用失败。

- retrieval.search 88bda0b31fdcf907 父 679afa000bdab308 UNSET 254 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.scores=[1.0], app.retrieval.chunk_ids=[P1/v2#1], app.retrieval.hit_count=1}, capacity=128, totalAddedValues=4}`
- llm.chat 0f9e1544f6dca8ef 父 679afa000bdab308 ERROR 269 µs `AttributesMap{data={gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, error.type=dev.opscopilot.agent.ModelPort$Timeout, app.attempt=1, langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=6}`
- message.persist d16c9428e6d55b6a 父 679afa000bdab308 UNSET 291 µs `AttributesMap{data={app.message_id=887c784f-53a4-4751-9c5d-c1c7633c4d3c}, capacity=128, totalAddedValues=1}`
- agent.request 679afa000bdab308 父 0000000000000000 ERROR 969 µs `AttributesMap{data={app.run_id=57c185cf-57a7-4865-a7df-1d73fd43a5f6, app.outcome=timeout, error.type=dev.opscopilot.agent.ModelPort$Timeout, app.message_id=887c784f-53a4-4751-9c5d-c1c7633c4d3c}, capacity=128, totalAddedValues=4}`
