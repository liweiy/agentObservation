# W1 Collector → Langfuse 实测

本机 Compose，Langfuse 3.227.1，Collector Contrib 0.123.0，Java Agent 2.15.0。重启 demo JVM 后，按原消息查询得到相同 Trace ID。随后通过 Langfuse GET /api/public/traces/{traceId} 获取并核对以下记录。

[查看 Trace 7461d89bc26aa60ea414c28a9996e952](http://localhost:13000/project/agent-w1/traces/7461d89bc26aa60ea414c28a9996e952)

| 业务 Span | ID | 直接父级 |
|---|---|---|
| agent.request | 99082f1a928b9c60 | 业务入口 |
| retrieval.search | 1eb606c46c4cc074 | agent.request |
| llm.chat | 7dba2b3538b886ec | agent.request |
| message.persist | 5b80e5dc30a634c1 | agent.request |

模型类型 GENERATION，模型 demo-stub，合成用量 24 输入、5 输出、合计 29。界面可额外显示 HTTP/JDBC 自动埋点。该轮使用文件型 H2，PostgreSQL 重启测试见 restart.md。本轮没有部署到 k3d 或调用付费模型。
