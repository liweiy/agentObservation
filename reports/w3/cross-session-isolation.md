# 并发隔离

同账号两个会话和另一账号会话并行执行。分别回查四轮完整记录，跨账号读取和反馈均返回 404，过期 revision 返回 409。

- 04eee04d-99e4-4982-afa5-338276242c39 80.00 [Trace](http://localhost:13000/project/agent-w1/traces/f321f62b16b0ae03a4931d0a795d21b9)
- a585e70b-7426-49bd-844f-e9ebc0ff8495 40.00 [Trace](http://localhost:13000/project/agent-w1/traces/5f1c08667b136115ee8e7b144f4239bd)
- 4bdb0635-967e-4b90-83cf-e93bc0b729af 80.00 [Trace](http://localhost:13000/project/agent-w1/traces/00d13f079625589ceb9fc50bbb1c6563)
