# 评估边界

过程检查 metric、activity、region、platform、currency、day、zone，结果按 BigDecimal 比较金额。两者任一不满足均阻断。输入无效、预算不足或 Judge 格式失败均返回 eval_failed，不计作低分。

Judge 验证接口只接受 grade 为 0–3 的整数和非空 evidence。真实评分与人工校准尚未完成。后续需匿名双人盲标、仲裁和留出集，按同一样本交换次序、加入无关冗言、遮蔽模型名、插入不可信指令做偏差对照。上线前需对二元与四档标签分别核对混淆矩阵、一致率、加权 κ 与误放行。当前不允许用模型评分替代硬规则。
