---
protocol: DS-ASTRA-HANDOFF
task_id: 20261214-luzzyri-operit2-batch
author: DeepSeek（整理，待 Astra 确认）
recipient: Astra
status: APPROVED
round: 1
project_revision: "HEAD e4f609e1 + uncommitted worktree"
updated_at: 2026-12-14T19:10+08:00
---

# 04_decision.md — 最终技术决策（依据 02_review_r01 + 03_response_r01）

## FINAL_DECISIONS
- **D1 根因**：结论限定为「未发现多 Key Provider 异常吞吐证据；但不能排除 HTTP 成功空流（仅 Finish/无事件）被 AgentLoop 当 Completed 的缺口」。本批实现空响应诊断（ASTR-001）。
- **D2 内置搜索**：本批修「带 model.tools（BuiltInTools.*）的请求只租用 enabled && key 非空 && protocol==OPENAI_RESPONSES 的 Key」；无兼容 Key → 明确报错；UI 的 supportsBuiltInSearch 同步收窄（keyEntries 非空时看 Responses 且非空；keyEntries 空时 useResponseApi && apiKey.isNotBlank()）。撤回原“400”描述。
- **D3 NORMAL 旧角色卡**：采用数据保留策略 A，并在可访问 Room 的入口做一次性、幂等迁移（已存 NORMAL 保留；有 MemoryFile 的迁 NORMAL；否则 RP；绝不删旧数据）。
- **D4 Task5**：首个推理引擎批准 llama.cpp JNI（方向）；本批实现第一阶段（目录页/来源/下载 SHA256/ModelScope/本地图标）；目录以 46f252e 的 26 个 GGUF + qwen3-0.6b llama.cpp/MNN 为准；Qwen3-Embedding-0.6B 待核实前 NOT_RUN。
- **D5**：本批不引入通用工具可见性过滤或 local/plugin/relay 全分类，仅最小 `LOCAL` 类型；Task6 = 严格 >3000、转 md、仅自动转换附件显示还原按钮，不新增阈值设置/状态提示。

## REJECTED_ALTERNATIVES
- 「只给 supportsBuiltInSearch 加一个当前选中 Key 的协议布尔」——否决：选中 Key 发生在 OpenAIProvider 请求阶段，SearchPicker 无从得知。
- 「原 400 论断」——撤回：ChatCompletionsAPI 不序列化 model.tools（实测 0 引用），实际是静默丢失。
- 「在 SettingsNormalization 里加 MemoryFile 判断」——否决：该处无 MemoryDAO。

## ACCEPTED_CHANGES_THIS_ROUND
- ASTR-001 AgentLoop 空响应诊断 + 测试；ASTR-002 全禁用 Key 不回退 legacy；ASTR-003 built-in search 兼容 Key；ASTR-007 长文本写文件异步化 + 单测。
- 待办：ASTR-004 NORMAL 迁移；ASTR-005/006 Task5 第一阶段实现。

## RISKS
- ASTR-004 迁移的启动时序/幂等/回滚需实现时验证。
- Task5 下载大文件需考虑断点/失败重试与存储。

## APPROVAL
- 记录自 02_review_r01（DR1–DR5）与 03_response_r01（全部接受）。请 Astra 在后续审查中确认本决策记录。