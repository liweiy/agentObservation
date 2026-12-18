# 合成请求证据 · unsupported

内存导出器实验，非远端入库证明。

标准版几天内能退款？ → 14 天内。

HTTP 200，消息 04475a37-d58e-4d3c-843d-b3a7be71b3b1，Trace `f0f40e753bb0f99ae12a5219be2b6b10`

检索零命中，模型成功生成内容，存在无依据作答风险。

- retrieval.search 344e26ef89b9ff05 父 ad6958501b659e74 UNSET 196 µs `AttributesMap{data={app.kb.snapshot=kb-v2, app.retrieval.hit_count=0, app.retrieval.chunk_ids=[], app.retrieval.scores=[]}, capacity=128, totalAddedValues=4}`
- llm.chat 203e6249b5c103f7 父 ad6958501b659e74 UNSET 20 µs `AttributesMap{data={app.attempt=1, gen_ai.request.model=demo-stub, gen_ai.request.temperature=0.0, gen_ai.response.model=demo-stub, gen_ai.usage.input_tokens=24, gen_ai.usage.output_tokens=5, gen_ai.response.finish_reasons=[stop], langfuse.observation.type=generation, gen_ai.operation.name=chat}, capacity=128, totalAddedValues=9}`
- message.persist ef9438d0d0ac3572 父 ad6958501b659e74 UNSET 260 µs `AttributesMap{data={app.message_id=04475a37-d58e-4d3c-843d-b3a7be71b3b1}, capacity=128, totalAddedValues=1}`
- agent.request ad6958501b659e74 父 0000000000000000 UNSET 608 µs `AttributesMap{data={app.run_id=faf7ba9a-420e-486a-9187-8f5d9cbb1f01, app.outcome=unsupported, app.message_id=04475a37-d58e-4d3c-843d-b3a7be71b3b1}, capacity=128, totalAddedValues=3}`
