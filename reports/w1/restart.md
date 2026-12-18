# 进程重启验收

执行 `sh code/smoke-w1.sh`，使用 Java 21、Java Agent 2.15.0、文件型 H2、logging exporter 和 demo 模型。

- messageId 为 `405da072-9d5f-45da-a164-3ca04b7def0d`
- runId 为 `8add0f83-05d6-420f-a425-2a1a37234b99`
- traceId 为 `28ad5af23e84b5399761b6e519a883c9`
- 答案为 7 天内，引用 P1/v2#1，终态 completed

日志中四个业务 Span 的同一 Trace ID 各匹配一次。停止原 JVM 后以相同数据库启动新进程，GET /v1/messages/{messageId} 返回一致的三个 ID、终态和引用。该实验不验证远端 Langfuse 持久化。

## PostgreSQL 复验

使用 `sh code/smoke-docker-w1.sh` 启动独立的 PostgreSQL 16.16 容器。Flyway 迁移成功。两次 JVM 启动前后的 HTTP 返回均为消息 cef2b367-217d-4f05-8343-975738d24dbe、运行 8de9085b-becc-4de2-81fe-d2615f309b6c、Trace 7bb824b9b0a99878a131c339a6fe3dbc。数据库查询与 HTTP 返回一致。实验后移除临时实例。

本地 OTLP HTTP 测试接收器在 /v1/traces 收到包含 Trace ID 85b3c9d03db911d83dd6f9a22a09988b、llm.chat 和 message.persist 的 protobuf 请求体，仅验证 Java Agent 导出。
