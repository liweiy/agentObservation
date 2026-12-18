# 第二周观测契约

RunContext 固定字段白名单，业务 Span 写 app.*，适配层映射 langfuse.trace.metadata.*。模型 Span 另写 generation。prompt_id=refund，清单使用原始 UTF-8 字节的 SHA-256，启动校验，新增版本不得覆盖旧文件。embedding_hash 为 none 的哈希，当前使用商品和政策词匹配。P1/v1 已失效，P1/v2 是唯一有效标准版来源。

run_summary 保存冻结配置与标志，run_stage 每次物理调用一行。计时为串行阶段，微秒。根业务时间从开始记账至消息入库，间隙含调度、埋点、响应写出和舍入，额外账本写入可从外层 agent.request 观察。同步模型仅能测首次完整输出，不能推算供应商首 token。缺少向量查询或工具阶段时不虚构耗时。未来引入并行调用需调整为区间并集。

价格按调用日 UTC 生效，输入含缓存。USD = ((输入−缓存)×输入价 + 缓存×缓存价 + 输出×输出价) / 1000000。无价格或缺用量标记 unknown_cost。默认价格仅适用合成模型。重复只在一次同步运行内匹配，指纹含 run_id、检索条件和知识快照，模型另含命中内容、提示词、模型及参数。跨请求不关联用户问题。

demo 的 GET /v1/runs 返回最近 500 次中符合所有条件的记录。flag 可取 timeout、zero_hits、retry、repeat_search、slow_low_tokens（小于 64 token 且至少 100ms）、high_cost（已知成本超过 0.000070 USD）、unknown_cost 或终态。可组合 model、arm、experiment_id、sample_id、prompt_version 和 trace_id。Langfuse Traces 按 metadata 的 experiment_id、arm 等过滤。账本按 traceId 索引，阶段含 spanId。指标 agent_stage_seconds 和 agent_tokens_total 仅使用固定枚举标签。

live 的 SSE 使用首个非空 delta 内容测量 app.ttft_us（模型调用开始计时）与 agent_ttft_seconds。first_output_us 则从业务入口计时。最终 usage 块含缓存读取，断流无用量时标为未知。demo 不上报虚构的 TTFT。实验仅关闭 JDBC 自动埋点，保留四个业务 Span。
