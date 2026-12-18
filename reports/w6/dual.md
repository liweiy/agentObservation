# 跨服务验证

[Langfuse](http://localhost:13000/project/agent-w1/traces/54eb8b3d87102ef1c6b58e05cb4898fa) · [Tempo](http://127.0.0.1:13200/api/traces/54eb8b3d87102ef1c6b58e05cb4898fa)

两端 Trace 与 Span ID 集合、父级一致。服务名来自 Tempo Resource。

服务 | Span | ID | 父级
---|---|---|---
marketing-service|POST /internal/query|b2968ba742a76d98|027127aecc210829
marketing-service|marketing.query|e903e5848134f806|b2968ba742a76d98
agent-app|context.assemble|70896b1a35b81a71|9b64cbf9d2fb1c13
agent-app|agent.route|2b97bb3462bf155c|9b64cbf9d2fb1c13
agent-app|agent.query|4b037d4a699fc9f1|9b64cbf9d2fb1c13
agent-app|execute_tool marketing.query|39975e5bf671e87b|9b64cbf9d2fb1c13
agent-app|message.persist|d34e61336620055d|9b64cbf9d2fb1c13
agent-app|agent.request|9b64cbf9d2fb1c13|ab8022bfb7c67060
agent-app|POST /v1/sessions/{id}/turns|ab8022bfb7c67060|
agent-app|POST|027127aecc210829|39975e5bf671e87b
