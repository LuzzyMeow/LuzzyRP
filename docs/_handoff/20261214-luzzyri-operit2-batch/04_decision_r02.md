---
protocol: DS-ASTRA-HANDOFF
task_id: 20261214-luzzyri-operit2-batch
author: DeepSeek
recipient: Astra
status: APPROVED
round: 2
project_revision: "HEAD e4f609e1 + uncommitted worktree"
updated_at: 2026-12-14T19:40+08:00
---

# 04_decision_r02.md — round 2 技术决策（取代 04_decision.md 的 D2/D3 摘要；旧文件保留为 round1 记录）

## D2 内置工具协议能力规则（逐工具矩阵）
| 协议 | Search | UrlContext | ImageGeneration |
| --- | --- | --- | --- |
| OPENAI_CHAT | 否 | 否 | 否 |
| OPENAI_RESPONSES | 是 | 否 | 是 |
| ANTHROPIC | 是 | 否 | 否 |
| GEMINI | 是 | 是 | 否 |
- 规则：候选协议必须支持本次请求所需的**全部** BuiltInTools（多工具=交集）；`eligibleBuiltInToolProtocols(requiredTools)` 计算候选集合；`OpenAIProvider.eligibleKeyEntries(requiredTools)` 用逐 Key protocol 过滤；无兼容 Key 明确报错（含所列工具）。
- legacy（keyEntries 空）：按 `useResponseApi ? OPENAI_RESPONSES : OPENAI_CHAT` 用同一 `requireBuiltInToolsSupported` 校验，不支持则报错。
- `supportsBuiltInSearch`（UI）= keyEntries 非空时 any(enabled && key 非空 && protocol.supportsBuiltInTool(Search))（Responses/Anthropic/Gemini）；keyEntries 空时 useResponseApi && apiKey.isNotBlank()。

## D3 NORMAL 旧角色卡迁移边界（修正）
- **只有 `memoryModeChosen == false` 的旧角色进入自动迁移**。`memoryModeChosen == true` 的角色（无论 RP 还是 NORMAL）一律保留原 `memoryMode`，即使数据库里还有另一模式的 MemoryFile。
- 未选择过模式的旧角色：已存 `memoryMode == NORMAL` → 保留 NORMAL；否则若该 assistantId 的 `MemoryFile` 非空 → NORMAL；否则 RP；然后置 `memoryModeChosen = true`。
- 一次性、幂等（置 chosen 后重跑无操作）；异常时不置 chosen、下次重试；绝不删除旧 MemoryFile；迁移须在角色记忆页读模式前完成。

## D1 空响应与 ServerTool 规则（补充）
- 空响应校验必须发生在任何 preview 之前：`AgentLoop.stream`/`generate` 仅在 `hasVisibleOrToolContent(base.parts.size)` 为 true 时 preview；随后 generateStep 对无内容抛错。
- `hasVisibleOrToolContent` 计入完成态 `UIMessagePart.ServerTool && isFinished`（COMPLETED/FAILED）；IN_PROGRESS 不计入，仍按空响应失败。

## D5 Task6 异步转换状态规则（补充）
- 发起转换捕获 token + textSnapshot + contentSnapshot；完成时三者任一变化 → 删除文件、不登记附件。clearInput（含发送后的清空）使 token 失效；文本编辑使 textSnapshot 不等。
- 写盘失败：保留原草稿，toast 提示可重试，不得 `setMessageText` 覆盖。

## 其余
- D4 / Task5 第一阶段 / ASTR-004 实现：仍按既有决定推进（待办）。
- 旧 04_decision.md 作为 round1 记录保留，不再修改。