# 合成请求证据 · retry

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 7 天内。

HTTP 200，消息 2af30c2c-1752-4e87-9721-ff82b1d297cb，Trace `4857ac706ccca4b7c776b014dd6a7579`

首次结构校验失败，重试成功。

- retrieval.search f4515f2e087aa8d7 父 486358b0e639c103 UNSET 216 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.scores=[1.0], app.retrieval.chunk_ids=[P1/v2#1], app.retrieval.hit_count=1}, capacity=128, totalAddedValues=4}`
- llm.chat 24928e0cf5269c07 父 486358b0e639c103 ERROR 58 µs `AttributesMap{data={gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, error.type=dev.opscopilot.agent.ModelPort$InvalidResponse, app.attempt=1, langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=6}`
- llm.chat 92c6ffb589c59494 父 486358b0e639c103 UNSET 14 µs `AttributesMap{data={gen_ai.request.model=demo-stub, gen_ai.response.model=demo-stub, gen_ai.request.temperature=0.0, gen_ai.response.finish_reasons=[stop], app.attempt=2, langfuse.observation.type=generation, gen_ai.operation.name=chat, gen_ai.usage.input_tokens=24, gen_ai.usage.output_tokens=5}, capacity=128, totalAddedValues=9}`
- message.persist 8e0dd5f929ef6e6b 父 486358b0e639c103 UNSET 275 µs `AttributesMap{data={app.message_id=2af30c2c-1752-4e87-9721-ff82b1d297cb}, capacity=128, totalAddedValues=1}`
- agent.request 486358b0e639c103 父 0000000000000000 UNSET 701 µs `AttributesMap{data={app.run_id=7e565e43-479c-4a0d-9d51-ceee5572956b, app.outcome=completed, app.message_id=2af30c2c-1752-4e87-9721-ff82b1d297cb}, capacity=128, totalAddedValues=3}`
