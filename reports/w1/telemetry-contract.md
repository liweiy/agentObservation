# W1 观测契约

每次有效请求有一个 agent.request，继承 HTTP 上下文。所有标识均为随机 UUID 或 OTel 生成的 Trace ID。禁止上报输入、回答、凭据和异常文本。

| Span | 属性与类型 | 约束 |
|---|---|---|
| agent.request | app.run_id、app.message_id、app.outcome 字符串 | 覆盖检索、调用、SSE 写出和落库 |
| retrieval.search | app.kb.snapshot 字符串、app.retrieval.hit_count 长整型、chunk_ids 字符串数组、scores 双精度数组（后两项前缀 app.retrieval.） | 只返回生效版本，零命中不是执行错误 |
| llm.chat | gen_ai.request.model、gen_ai.response.model、gen_ai.response.finish_reasons、gen_ai.usage.input_tokens、gen_ai.usage.output_tokens、app.attempt | 每次物理调用一条，未知用量省略，桩用量仅为合成值 |
| message.persist | app.message_id | 索引关联 run、trace、状态和引用，不存问题与回答原文 |

耗时由 Span 起止时刻给出。超时、非法结构和上游失败标记 ERROR，error.type 只允许受控类型。无依据作答通过 app.outcome=unsupported 标识。SSE 以输出流写出并 flush 为结束边界，客户端断连在写出异常时识别。
