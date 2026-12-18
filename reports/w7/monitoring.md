# 质量与采集监控

指标 agent_session_turns_total 按 consistent/drift 分组，agent_feedback_total 按 positive/negative 分组。参见 deploy/overlays/next/alerts.yaml。先查同一时间窗、版本和人群的请求数，再检查有效评分覆盖率与失败率。若均分 0.8 → 0.9 但覆盖率 90% → 30%，结论为证据不足。检查投递队列、抽样分群与模型变更。

当前为本机全采样。生产建议为不同环境设置独立密钥、项目与服务身份，对成功样本固定比例随机抽样，保留异常，按完整 Trace 路由做尾部采样。反馈晚到时从业务表补证据。尚未验证生产权限或实际告警投递。
