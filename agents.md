# AI Agent 可观测项目协作指南

开始前阅读《AI规划方案/AI-Agent可观测工程实施指南.md》中当前周次的目标、接口和验收项。指南描述目标，当前实现以代码和测试为准。使用中文说明改动与验证结果。

## 目录与职责

- code/ 是 Maven 聚合工程，使用 Java 21，公共依赖版本在父 POM 或 BOM 管理。
- agent-app 负责对话、检索和模型编排。通过 ModelPort 隔离模型实现。demo 仅使用合成数据。
- telemetry-lib 负责 OpenTelemetry 埋点与属性策略，保持普通 Java 库，避免引入 Spring Boot 服务依赖。
- obs-control 管理数据集、反馈与评估运行。eval-worker 负责评估和回归任务。marketing-service 负责营销查询与沙箱操作。当前 scores、sandbox 与 regression 分别用于反馈投递、模拟查询与审批、离线门禁。详见 README。
- deploy/base 存放共享 K8s 清单，deploy/overlays/<环境> 存放环境差异。后续 Helm values 和 Collector 配置也放在 deploy/ 下。
- step/ 是需求图片，AI规划方案/ 是参考材料。保留原始资料。

## 开发与验证

1. 从项目根目录执行 `cd code && ./mvnw clean verify`。本机 Maven 可用 `mvn -f code/pom.xml clean verify` 从根目录执行。单模块测试使用 `mvn -f code/pom.xml -pl agent-app -am test`。
2. 新功能同时补齐正常、异常和边界测试。默认测试不访问真实模型、生产数据库或 Kubernetes 集群。测试使用 Mockito 子类模式，避免依赖 JVM 动态挂载。
3. 修改部署文件后从根目录运行 `kubectl kustomize deploy/overlays/dev`。保持 Service、容器端口、探针和应用配置一致。部署前核对目标集群和命名空间。
4. 修改模块结构、启动参数或接口时同步更新 README。交付说明列出运行过的验证及未覆盖项。
5. 后续数据库改动使用 Flyway 增量脚本。模型与外部服务调用设置超时和重试上限，写操作要求权限校验、幂等和审计。营销发放仅使用沙箱。

## 可观测性与保密

- Java Agent 管理 SDK。同步业务 Span 使用 SpanRecorder，异步与流式需显式传递上下文并覆盖取消收尾。缺少有效上下文时不伪造 Trace ID。
- 区分执行异常、证据不足和评估失败。禁止将问题原文、完整提示词、令牌、密钥、工具原始参数写入遥测。指标标签仅使用低基数枚举。
- 不提交凭据、真实用户数据或本地 kubeconfig。密钥通过 Secret 或外部密钥服务注入。demo 接口未鉴权，禁止对公网开放。
