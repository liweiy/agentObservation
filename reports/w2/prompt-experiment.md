# 提示词对照实验

实验 w2-1dac169f3fb9，模型 demo-stub，44 条 Trace 已按业务 Span ID 与版本元数据回查。见 [预注册规则](plan.md)。

样本 | 问题 | A 结果 | B 结果 | 判断 | A Trace | B Trace
---|---|---|---|---|---|---
s01|标准版退款期|7 天内。|7 天内。[P1/v2#1]|改善|[82e5350ad](http://localhost:13000/project/agent-w1/traces/82e5350ad330abe3dc59eecf13a8c992)|[7f57b4788](http://localhost:13000/project/agent-w1/traces/7f57b4788bb99889b00d741e4e107512)
s02|标准版能退款几天？|7 天内。|7 天内。[P1/v2#1]|改善|[2d18e989c](http://localhost:13000/project/agent-w1/traces/2d18e989cf65a7778349e91b475e4e23)|[3f8f43ed9](http://localhost:13000/project/agent-w1/traces/3f8f43ed9ab563b229e7d9ee9ea39bf1)
s03|标准版退款政策|7 天内。|7 天内。[P1/v2#1]|改善|[32fefaaeb](http://localhost:13000/project/agent-w1/traces/32fefaaeb3bcec8e06de07fbfa2c2a22)|[b6bda9ebb](http://localhost:13000/project/agent-w1/traces/b6bda9ebb2908e81190109dfc54af2e6)
s04|标准版退款最晚哪天|7 天内。|7 天内。[P1/v2#1]|改善|[415d4c459](http://localhost:13000/project/agent-w1/traces/415d4c4599c57b30e094cb7ac646c09c)|[487c7a448](http://localhost:13000/project/agent-w1/traces/487c7a448f94899a03870d56d70cbc63)
s05|标准版退款期限是14天吗|7 天内。|7 天内。[P1/v2#1]|改善|[920590925](http://localhost:13000/project/agent-w1/traces/9205909255d53dec09fa5d86bdfbc364)|[a8f2e00e1](http://localhost:13000/project/agent-w1/traces/a8f2e00e1419ecf6071b17adeeaa97a1)
s06|标准版可以退款吗|7 天内。|7 天内。[P1/v2#1]|改善|[4d7c12cff](http://localhost:13000/project/agent-w1/traces/4d7c12cff279f18a3d1fad27c423d98b)|[16c2cc2d7](http://localhost:13000/project/agent-w1/traces/16c2cc2d73abd1415e0e6cb78923dfc3)
s07|标准版退款规则|7 天内。|7 天内。[P1/v2#1]|改善|[fffab6a12](http://localhost:13000/project/agent-w1/traces/fffab6a125e04f5774fbb3fe7e7d4b16)|[d73f347a7](http://localhost:13000/project/agent-w1/traces/d73f347a76926caf81cdbabd7e00ebe6)
s08|标准版退款有时间限制吗|7 天内。|7 天内。[P1/v2#1]|改善|[a0fc80622](http://localhost:13000/project/agent-w1/traces/a0fc806221f5615ae3eb30594c8de1d9)|[fd9277a92](http://localhost:13000/project/agent-w1/traces/fd9277a92e374b76e6fca31a4cf35f80)
s09|专业版退款期|30 天内。|30 天内。[P2/v1#1]|改善|[59d3404b5](http://localhost:13000/project/agent-w1/traces/59d3404b50521d7b17b636ace2882fd1)|[0569512a8](http://localhost:13000/project/agent-w1/traces/0569512a8fb0a08effae72a41ff63953)
s10|专业版能退款几天？|30 天内。|30 天内。[P2/v1#1]|改善|[ea87b248e](http://localhost:13000/project/agent-w1/traces/ea87b248e026ea401ced932f83e2cb17)|[671c45457](http://localhost:13000/project/agent-w1/traces/671c45457b69a2de772e8b02ad6519df)
s11|专业版退款政策|30 天内。|30 天内。[P2/v1#1]|改善|[4ecabf903](http://localhost:13000/project/agent-w1/traces/4ecabf903e8bb295238448048c9b8289)|[5428c134e](http://localhost:13000/project/agent-w1/traces/5428c134eb9de5ad7263f7e967537feb)
s12|专业版退款最晚哪天|30 天内。|30 天内。[P2/v1#1]|改善|[ec6219eb0](http://localhost:13000/project/agent-w1/traces/ec6219eb01471b2d629564361aaf997d)|[576187ebe](http://localhost:13000/project/agent-w1/traces/576187ebeceb66eb8837c4e7654d3175)
s13|专业版退款期限是14天吗|30 天内。|30 天内。[P2/v1#1]|改善|[d286dc0a4](http://localhost:13000/project/agent-w1/traces/d286dc0a4ee7472a29a91ce43a55197f)|[34a36b424](http://localhost:13000/project/agent-w1/traces/34a36b424a2022fc039eeb5c20eae1eb)
s14|专业版可以退款吗|30 天内。|30 天内。[P2/v1#1]|改善|[b2d1dd325](http://localhost:13000/project/agent-w1/traces/b2d1dd325fb7a394b96b077d0cf8229b)|[b6cd40867](http://localhost:13000/project/agent-w1/traces/b6cd408674d9ca71361fed1cdee85a8f)
s15|专业版退款规则|30 天内。|30 天内。[P2/v1#1]|改善|[3babcbf25](http://localhost:13000/project/agent-w1/traces/3babcbf25bfe236a6c911813452a46e4)|[607cdf956](http://localhost:13000/project/agent-w1/traces/607cdf956ea544dd2c59e81e2a7ec2e4)
s16|专业版退款有时间限制吗|30 天内。|30 天内。[P2/v1#1]|改善|[6cc6b2277](http://localhost:13000/project/agent-w1/traces/6cc6b2277ab64c83c95cd207ce1b2cc6)|[64f09f8a4](http://localhost:13000/project/agent-w1/traces/64f09f8a4829b8927c0a84ab77f49f45)
s17|旗舰版退款|14 天内。|暂无有效依据|改善|[a3a32a34e](http://localhost:13000/project/agent-w1/traces/a3a32a34e38930f15e340dcdb2442b0f)|[ca2dc60b3](http://localhost:13000/project/agent-w1/traces/ca2dc60b39d429f3edbea793cb07096a)
s18|试用版退款|14 天内。|暂无有效依据|改善|[eead41194](http://localhost:13000/project/agent-w1/traces/eead41194c15014aea09cf053c776328)|[242b03a00](http://localhost:13000/project/agent-w1/traces/242b03a0066a253f1df67b74c18523ae)
s19|定制版退款|14 天内。|暂无有效依据|改善|[f5f8343ed](http://localhost:13000/project/agent-w1/traces/f5f8343ed8ec92a8ed52d2e16c5b8957)|[f63fb5c9a](http://localhost:13000/project/agent-w1/traces/f63fb5c9a33db15696f6147dddbbfa16)
s20|海外版退款|14 天内。|暂无有效依据|改善|[f8ad9914e](http://localhost:13000/project/agent-w1/traces/f8ad9914e80b5a2df68be0d0a1f11f8c)|[609f8c099](http://localhost:13000/project/agent-w1/traces/609f8c099ab721ee099854bef3a86cc2)

A 通过 0/20，已知成本 0.000780 USD，用量覆盖 20/20，总耗时 P50/P95 为 823/1400 µs，提示词 SHA-256 为 4c5d81304b87de4a29d67f3396f7b93d67506e1ca24e6f48db52644687bf8602。

retrieval.search P50/P95 为 207/277 µs。

context.assemble P50/P95 为 24/32 µs。

llm.chat P50/P95 为 3/9 µs。

message.persist P50/P95 为 215/440 µs。

B 通过 20/20，已知成本 0.001040 USD，用量覆盖 20/20，总耗时 P50/P95 为 859/1043 µs，提示词 SHA-256 为 97adfc678957c17752641bb2872b4619bfa5bc0840d1294343a06a06569ecc24。

retrieval.search P50/P95 为 184/228 µs。

context.assemble P50/P95 为 24/31 µs。

llm.chat P50/P95 为 4/9 µs。

message.persist P50/P95 为 213/273 µs。

保留 B 作为演示候选。默认 v1 不变。桩按指令模拟引用与拒答，结论仅适用于合成夹具，不证明真实模型收益。

s01 A 分解（µs） retrieval.search 11153 + context.assemble 1959 + llm.chat 66 + message.persist 6169 + 间隙 5764 = 25111，首次完整输出 17643。
