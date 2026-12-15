# 文档索引（docs/00_INDEX.md）

ID| PATH | CATEGORY | SUMMARY | STATUS
---|---|---|---|---
DOC-001| rp-hub-development.md | development | RP-Hub 桥接/导出/快照/同步历史细节 | active
DOC-002| superpowers/plans/2026-12-14-luzzyri-bilibili-video-tool.md | plan | B 站视频工具计划 | active
DOC-003| operit/REFERENCE.md | research | Operit2 只读参考克隆说明（提交 46f252e3，稀疏检出） | active
DOC-004| operit/COMPARISON.md | research | Operit2 与 LuzzyRi 横向对比与择优建议 | active
DOC-005| operit/LOCAL_MODELS.md | research | 本地模型页设计与模型目录（含 Qwen 嵌入 0.6B、ModelScope 源） | active
DOC-006| analysis/20261214-static-analysis.md | analysis | STA1N/SSLL 无输出与普通记忆展示静态分析 | active
DOC-007| _handoff/PROTOCOL.md | handoff | 模型交接协议（历史） | historical
DOC-008| architecture/local-inference.md | architecture | llama.cpp JNI 本地推理（聊天 + Qwen3 Embedding）架构：上游 v1.1.1/1579b025、hf-mirror 优先下载、pooling 实测、测试与未完成项 | active
HANDOFF-001| _handoff/20261214-luzzyri-operit2-batch/00_discussion.md | handoff | 与 Astra 的讨论议题摘要 | ready_for_review
HANDOFF-002| _handoff/20261214-luzzyri-operit2-batch/01_plan.md | handoff | Task1-6 计划+讨论+REVIEW_INDEX | ready_for_review
HANDOFF-003| _handoff/20261214-luzzyri-operit2-batch/02_review_r01.md | handoff | Astra r01 审查(final CHANGES_REQUIRED) | active
HANDOFF-004| _handoff/20261214-luzzyri-operit2-batch/03_response_r01.md | handoff | DeepSeek 对 ASTR-001..007 逐条回应(全部接受，含纠正) | active
HANDOFF-005| _handoff/20261214-luzzyri-operit2-batch/04_decision.md | handoff | 最终技术决策(DR1-DR5) | active
HANDOFF-006| _handoff/20261214-luzzyri-operit2-batch/05_execution.md | handoff | 本批执行记录（历史）：O1–O10 对照、Round 1–4 实现与实测；Astra round 8 ACCEPTED；app 897 / ai 323 全绿；NOT_RUN 项见文内 | historical
HANDOFF-007| _handoff/20261214-luzzyri-operit2-batch/02_review_r02.md | handoff | Astra r02 审查(CHANGES_REQUIRED, ASTR-008..013) | active
HANDOFF-008| _handoff/20261214-luzzyri-operit2-batch/03_response_r02.md | handoff | DeepSeek 对 ASTR-008..013 逐条回应(全接受) | active
HANDOFF-009| _handoff/20261214-luzzyri-operit2-batch/04_decision_r02.md | handoff | round2 技术决策(D2 能力矩阵/D3 边界) | active

说明：Operit2 工作副本在 docs/Operit2/（.gitignore 忽略）；本文档仅索引正式文档。
说明：`_handoff/` 是按旧交接协议留下的历史记录，2026-12-14 起不再新建或续写此类文件；跨模型讨论记录保留在 Orca 会话中，可长期保留的结论才写入 docs/ 并按上表维护。