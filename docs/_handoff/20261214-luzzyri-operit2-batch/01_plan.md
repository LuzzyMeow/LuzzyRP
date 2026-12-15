# 01_plan.md — LuzzyRi Operit2 对标批次（讨论/计划）

## TASK_METADATA
- task_id: `20261214-luzzyri-operit2-batch`
- author: DeepSeek (Lead Engineer)
- recipient: GPT Astra (Technical Architect)
- status: `READY_FOR_REVIEW`
- round: 1
- project_revision: LuzzyRi `1.1.28 / 136`；git HEAD `e4f609e1` + 本轮未提交改动
- updated_at: 2026-12-14T18:20+08:00

## REQUIREMENTS（用户原始 6 项）
1. 新版 STA1N/SSLL 对话无输出，静态判断是 agent loop 还是非项目问题。
2. 普通记忆模式（NORMAL）需有类似 RP 的前端记忆条目展示；检查是否出问题、已有角色卡是否受影响。
3. 拉取 Operit2 仓库到 docs 供后续参考，并在 AGENTS.md 标注。
4. 横向对比 Operit2 的计划/目标等内置工具、agent loop 架构，择优优化项目。
5. 实现 Operit2 本地模型列表页并全面对标（含 Qwen 本地嵌入 0.6B、补充魔塔 ModelScope 官方源；本地供应商图标显示应用图标）。
6. 超长文本转文件：默认粘贴 >3000 字符自动转 md；文件上加“一键回到输入框”按钮；不做前端显示。

## SCOPE
- 只读静态审查 + 文档 + 低风险代码。允许：诊断、对比、Task6 实现、目录/设计。
## NON_GOALS
- 不引入子代理/任意代码执行；不做高风险架构重构；不在无引擎时伪造“本地模型可用”。

## ASSUMPTIONS
- A1：Task1 无真实 STA1N/SSLL Key，无法运行态复现，只能静态定位（运行态标 NOT_RUN）。
- A2：Task5 的“可用”依赖本地推理引擎；RikkaHub 现无引擎。
- A3：Task6 语义＝“默认开启、无设置开关、转 md、仅转换文件显示还原按钮”。

## CURRENT_ARCHITECTURE（要点）
- Agent：纯 Kotlin `ai/.../agent/AgentLoop.kt`，流式 `StreamChunk` 合并、工具审批、暂停续行。
- 供应商：`ProviderSetting` 密封类；`ProviderManager` 注册 `OpenAIProvider`；内置三站（STA1N/SSLL/DeepSeek）为 `MULTI_KEY_PROVIDER_IDS`，走 `ProviderKeyRuntime` 多 Key 轮换。
- 记忆：RP（`RpMemoryEntry` 逐轮总结）与 NORMAL（`MemoryFile` 角色级记忆库）双链路；`Assistant.memoryId = id.toString()` 隔离。
- 输入：`ChatInputState` + `ChatInput`（Compose `TextFieldState` + `ReceiveContentListener` 处理粘贴）。

## DISCUSSION_POINTS（请 Astra 重点讨论/裁决）

### D1. STA1N/SSLL 无输出的根因判定
- 我的结论：**非 agent loop、非内置供应商特判吞输出**。证据：AgentLoop.kt 本轮无 diff；多 Key 路径 `copy(apiKey=entry.key)` 正确；空 keyEntries 回退 legacy；SettingsNormalization 用 copyProvider 保留 apiKey/keyEntries。
- 请 Astra 复核：该结论是否成立？是否遗漏“某协议/模型下会空流”的路径？

### D2. supportsBuiltInSearch 判定粒度（拟改，需 approve）
- 现状（ProviderSetting.kt:43-50）：供应商级 `useResponseApi || keyEntries.any{OPENAI_RESPONSES}`。
- 风险：多 Key 混协议时，走 Chat Completions 的请求被附加仅 Responses 支持的 `web_search` → 可能 400。
- 拟改：按“本次选中 key 的协议”判定（在 dispatch 时传入该协议）。请裁决是否纳入本批。

### D3. NORMAL 老角色卡迁移策略（需产品裁决）
- 现状（SettingsNormalization.kt:115-118）：`!isBuiltIn && !memoryModeChosen` 强制 RP。旧 NORMAL 记忆卡（`MemoryFile`）升级后会被判 RP，旧记忆在 RP 界面不可见（数据未删）。
- 方案 A（保守，推荐）：无 memoryModeChosen 且存在 `MemoryFile` 数据的角色保持 NORMAL。方案 B：维持现状（统一 RP）。方案 C：允许“记忆数据为空时可切换模式”。请裁决。

### D4. Task5 本地推理引擎路线（阻塞）
- 选项：① llama.cpp JNI（GGUF，覆盖面广）；② MNN（阿里系，qwen 友好）；③ 复用现有 Rootfs 跑 llama.cpp 二进制（改动小但依赖 proot/终端）。
- 需先定路线，才能实现“可正常识别和使用”。请裁决路线与首期模型范围。

### D5. Task4 优化范围 & Task6 交互确认
- Task4：LuzzyRi 内置 `todo_*/goal_*/plan_*` 已对齐 operit2 核心；是否引入“按模式裁剪工具集（工具可见性过滤）”“供应商 local/plugin/relay 分类”？请定优先级。
- Task6：按“不做前端显示”，我移除了设置里的“粘贴长文本为文件/阈值”开关（改为默认>3000自动转 md）。请确认该理解正确。

## EXISTING_IMPLEMENTATION（本轮已落地）
- Task6 代码已完成并通过 `:app:compileGithubDebugKotlin`（EXIT=0 BUILD SUCCESSFUL）：
  - `ChatInputState` 增加 `addLongTextFile/isAutoConvertedTextFile/takeAutoConvertedFile`。
  - `ChatInput` 粘贴 >3000 字符转 md（`LONG_TEXT_TO_FILE_THRESHOLD=3000`），`state.addLongTextFile(...)`。
  - `AttachmentChips` 对自动转换文件显示“回到输入框”按钮（`onRevert`）。
  - `FilesManager.createChatTextFile` 默认 `pasted_text.md` / `text/markdown`。
  - `Settings.pasteLongTextThreshold=3000`；移除 General 设置的开关/滑块。
- Task3：`docs/Operit2/` 稀疏源码检出（commit `46f252e3`，仓库约 986MB 未全量）；AGENTS.md + .gitignore 已标注/忽略。
- 文档：`docs/analysis/20261214-static-analysis.md`、`docs/operit/{REFERENCE,COMPARISON,LOCAL_MODELS}.md`、`docs/00_INDEX.md`。

## REVIEW_INDEX（供 Astra 最小上下文审查）

```yaml
- path: rikkahub/ai/src/main/java/me/rerere/ai/provider/providers/openai/OpenAIProvider.kt
  priority: P0
  symbols: [streamText(107-144), dispatchStreamText(211-240), legacyStreamText(191-199), activeKeyEntries(180-181), auxiliaryKey(187-189)]
  reason: 多 Key 分派核心；判断“无输出”是否由供应商代码导致
  review_points: [空 keyEntries 回退 legacy, 按 entry.protocol copy(apiKey) 是否正确, 流式 finally 记录 usage 是否可能吞异常, 与 UsageRecorder/AgentLoop 的异常传播]
  evidence: 多密钥与 legacy 共用同一 ChatCompletionsAPI/ResponseAPI；异常经 withRetry 抛至 ChatService.addError
  dependencies: [rikkahub/ai/src/main/java/me/rerere/ai/provider/ProviderKeyRuntime.kt, rikkahub/app/src/main/java/me/rerere/rikkahub/data/ai/UsageRecorder.kt]
- path: rikkahub/ai/src/main/java/me/rerere/ai/provider/ProviderKeyRuntime.kt
  priority: P1
  symbols: [acquire(67-97), record(99-134), isOverBudget(136-150), estimateCost(152-)]
  reason: 并发槽/预算/成本估算是否影响请求
  review_points: [acquire 超时/预算错误文本, record 的 NonCancellable 文件写, estimateCost 网络调用是否在关键路径]
- path: rikkahub/ai/src/main/java/me/rerere/ai/provider/ProviderSetting.kt
  priority: P0
  symbols: [supportsBuiltInSearch(43-50), useResponseApi(104), keyEntries(108)]
  reason: D2 拟改点
  review_points: [供应商级 vs 每请求协议级判定, 混协议 web_search 误加]
- path: rikkahub/ai/src/main/java/me/rerere/ai/agent/AgentLoop.kt
  priority: P1
  symbols: [stream(117-149), run(49-68)]
  reason: 复核 agent loop 未被破坏（本轮无 diff）
  review_points: [首个 chunk 计时, 重试重置 attempt, 异常分类 StreamChunkHandlingException]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/data/datastore/SettingsNormalization.kt
  priority: P0
  symbols: [withBuiltInDefaults(22-52), 老卡迁移(115-118)]
  reason: D3 老角色卡迁移风险
  review_points: [copyProvider 是否保留 apiKey/keyEntries, RP 强制是否误伤旧 NORMAL 卡]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantMemoryPage.kt
  priority: P1
  symbols: [模式分支(162-188), NormalMemoryTab(194-360), entryPreviews(466-475)]
  reason: NORMAL 前端展示是否齐全
  review_points: [按目录分组, 标题/描述+前3条预览, 空态/禁用态]
  dependencies: [rikkahub/app/src/main/java/me/rerere/rikkahub/data/repository/MemoryRepository.kt]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/data/repository/MemoryRepository.kt
  priority: P1
  symbols: [Assistant.memoryId(229)]
  reason: 隔离一致性
  review_points: [是否回退 __global__]
  dependencies: [rikkahub/app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantDetailVM.kt#memoryIdOf(215-219)]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/data/ai/tools/AgentWorkTools.kt
  priority: P2
  symbols: [createAgentWorkTools(84-149)]
  reason: 与 operit2 计划/目标/待办对齐度
  review_points: [todo/goal/plan 覆盖, 是否需要 plan handoff/工具过滤]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/components/ai/ChatInput.kt
  priority: P1
  symbols: [LONG_TEXT_TO_FILE_THRESHOLD(130), receiveContentListener(558-591), contentReceiver(647)]
  reason: Task6 核心
  review_points: [仅 Text 粘贴分支, >3000 判定, 短文本 consume=false 回退, 与图片分支优先级]
  dependencies: [rikkahub/app/src/main/java/me/rerere/rikkahub/ui/hooks/ChatInputState.kt, rikkahub/app/src/main/java/me/rerere/rikkahub/data/files/FilesManager.kt]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/hooks/ChatInputState.kt
  priority: P1
  symbols: [addLongTextFile(155-158), isAutoConvertedTextFile(160), takeAutoConvertedFile(163-171), clearInput]
  reason: Task6 状态与还原
  review_points: [url->原文映射, clearInput 清理, appendText 还原不重复]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/components/ai/AttachmentChips.kt
  priority: P2
  symbols: [Document 分支(192-212), AttachmentChip.onRevert(220-268)]
  reason: 还原按钮仅对转换文件显示
  review_points: [物理文件删除时机, chip 布局]
- path: rikkahub/app/src/main/java/me/rerere/rikkahub/data/files/FilesManager.kt
  priority: P2
  symbols: [createChatTextFile(237-257)]
  reason: 生成 md 附件
  review_points: [扩展名/mime, trackManagedFile]
```

## DECISIONS_REQUIRED（需 Astra 裁决）
- DR1（D1）：确认 Task1 根因判定。
- DR2（D2）：是否本批修 `supportsBuiltInSearch` 为每请求协议级。
- DR3（D3）：旧 NORMAL 记忆卡迁移策略 A/B/C。
- DR4（D4）：Task5 引擎路线 ①/②/③。
- DR5（D5）：Task4 优化优先级；Task6“不做前端显示=移除设置开关”是否确认。

## RISKS
- R1：Task5 引擎若选 JNI，需新增 so/CMake，影响包体与 ABI；需单独评审。
- R2：Task2 迁移若改动默认，可能改变部分用户记忆可见性，需数据兼容与回滚方案。
- R3：Task6 移除设置项后，旧用户无法关闭自动转换（但可按需求默认开启）。
- R4：Task1 若真是站点 SSE 方言，需解码器兼容，属独立改动。

## TEST_PLAN
- Task6：单测覆盖 `ChatInputState` 转换/还原；`compileGithubDebugKotlin`；设备粘贴 3000+ 字符验证（NOT_RUN）。
- Task2：无 UI 改动则回归现有记忆测试；构造旧卡迁移用例。
- Task5：目录单测（源 URL/sha）、下载校验；引擎阶段单独 e2e。
- 全部：`assembleGithubDebug` + `adb install -r` 后按验收清单逐项（设备可用时）。

## ACCEPTANCE_CRITERIA
- Task1：Astra 认可静态结论与复现步骤。
- Task2：Astra 认可展示链路完整 + 迁移策略获批。
- Task3：docs/Operit2 可读、AGENTS 有标注。
- Task5：路线获批后 UI+引擎可用（本期仅设计）。
- Task6：粘贴>3000 生成 md、还原可用、编译通过、设备验证通过（设备后补）。

## PROJECT_REVISION
- `1.1.28 / 136`；HEAD `e4f609e1`；本轮未递增版本（未出 APK）。

## NEXT_ACTION
- 请 Astra 读取 `REVIEW_INDEX`，输出 `02_review_r01.md`（含对 D1–D5 的意见与批准/驳回）。
- 用户请把本任务目录 `docs/_handoff/20261214-luzzyri-operit2-batch/` 交给 Astra。