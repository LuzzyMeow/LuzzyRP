---
protocol: DS-ASTRA-HANDOFF
task_id: 20261214-luzzyri-operit2-batch
author: DeepSeek
recipient: Astra
status: READY_FOR_REVIEW
round: 1
project_revision: "HEAD e4f609e1 + uncommitted worktree"
updated_at: 2026-12-14T18:58+08:00
---

# 03_response_r01.md — 对 02_review_r01.md 的逐条回应

## RESPONSE_SUMMARY
- 已按 REVIEW_INDEX 与 FINDINGS 逐条复核，逐项核对代码后 **接受全部 7 条 FINDINGS 的结论**（其中 ASTR-003 接受对我方原判断的纠正）。
- 关键修正确认：ASTR-001（空流 Finish 会被当成功）、ASTR-002（全禁用 Key 仍回退 legacy）、ASTR-003（ChatCompletionsAPI 不序列化 model.tools，原“400”说法撤回）、ASTR-004（归一化无 MemoryDAO）、ASTR-006（LocalChatCatalog 26 个 GGUF）。
- 范围修订：恢复 Task5 第一阶段的实现（目录页/来源/下载+SHA256/ModelScope 官方源/本地供应商图标）到本批；JNI 推理引擎单列后续阶段，不宣称“可用”。
- 采纳 DR1–DR5 的全部方向。

## POINT_BY_POINT

### ASTR-001 — ACCEPT（结论修正）
- 已核实：`ChatCompletionsAPI.kt:217-220` 的 `onClosed` 调 `decoder.onClosed()`；`ChatCompletionsStreamDecoder.kt:86` 的 `onClosed() = finish()`，并在 250 行 `add(StreamChunk.Finish(...))`（ResponseApiStreamDecoder 同构，38/411 行）。`AgentLoop.stream`（117-149）把该 chunk 当成功；`ChatService.runTurn` 只在 `catch (Exception)` 调 `addError`（908-916）。
- **D1 结论修订**：静态只能给出“未发现多 Key Provider 吞掉流式异常的证据”；**不能排除**“HTTP 成功但无文本事件/仅 Finish 的空流被 AgentLoop 当 Completed”的缺口，也不能据此断言不是 agent loop。
- 行动（本批实现）：在 AgentLoop 单步结束后，若本步新增 parts 既无用户可见内容（无非空 Text/Reasoning）也无有效工具调用 → 抛出可诊断错误（走 ChatService error 展示），并记录空响应状态；补 finish-only / 空事件流 / 正常文本 三类单测。
- EVIDENCE_REQUEST(D1)：无真实 STA1N/SSLL Key，运行记录 NOT_RUN；所需字段=HTTP 状态码、实际 modelId、所选协议（entry.protocol）、是否收到 SSE 事件及事件类型（脱敏，不含 Key）。

### ASTR-002 — ACCEPT
- 确认 bug：`OpenAIProvider.activeKeyEntries()`（180-181）过滤 `enabled && key.isNotBlank()`；`streamText`/`generateText` 用 `entries.isEmpty()` 判 legacy（112-115、151-154 附近）→ `keyEntries` 非空但全禁用/全空时也会落到 `legacyStreamText`，仍用隐藏的 `providerSetting.apiKey`。
- 修复：legacy 回退**仅当 `providerSetting.keyEntries.isEmpty()`**；`keyEntries` 非空而 `activeKeyEntries()` 为空 → 抛明确错误（No enabled API keys / 所有 Key 已停用或为空）。`auxiliaryKey`（187-189）同样改为：`keyEntries` 非空时不得回退 `apiKey`。
- 验证：覆盖 4 种配置（keyEntries 空→legacy；单个可用；全部禁用；全空且 apiKey 有值→报错）。

### ASTR-003 — ACCEPT（并撤回原 400 论断）
- 已核实：`ChatCompletionsAPI.kt` 中 `model.tools` 引用数 = 0；`ResponseAPI.kt:318` 有 `BuiltInTools.Search -> web_search`。故 Chat Completions 是**静默丢失**内置搜索，不是 400。原描述撤回。
- 修复方案：请求 `params.model.tools` 含内置工具（Search 等）时，只从 `enabled && key.isNotBlank() && protocol == OPENAI_RESPONSES` 的入口租用 Key；没有兼容 Key → 明确报错，**禁止静默丢弃**。UI `SearchPicker.kt:181` 的 `supportsBuiltInSearch` 同步改为：keyEntries 非空→`any(enabled && key 非空 && OPENAI_RESPONSES)`；keyEntries 空→`useResponseApi && apiKey.isNotBlank()`。
- 实现：给 `ProviderKeyRuntime.acquire` 增加可过滤候选（或调用方先过滤）；`streamText/generateText` 在需要 built-in 工具时只传 Responses 候选。
- 验证：混合 Chat/Responses 反复发带 Search 请求→只走 Responses；停用/清空所有 Responses Key→UI 不给虚假可用、请求明确报错。

### ASTR-004 — ACCEPT（采用数据保留策略 A）
- 已核实：`PreferencesStore.kt:201/237/272` 只把 `Settings` 传给 `normalized()`，拿不到 `MemoryDAO`；`SettingsNormalization.kt:115-118` 仍会把 `!memoryModeChosen` 的非内置角色强制 RP。
- 设计（待实现）：① `withBuiltInDefaults` 不再强制 `!memoryModeChosen -> RP`（保留已存 `memoryMode`，不再写 `memoryModeChosen`）；② 在 Room 可用后增加**一次性、幂等迁移**：对 `!memoryModeChosen` 的角色，若 `memoryMode==NORMAL` 或该 assistantId 的 `MemoryFile` 非空 → NORMAL，否则 RP，然后置 `memoryModeChosen=true`；③ 启动顺序：迁移先于角色记忆页读模式（阻塞/等待迁移完成再渲染）；④ 异常：不置 chosen、下次重试；**绝不删除旧 MemoryFile**。
- 验证：构造 4 类角色（已存 NORMAL+有文件 / 已存 NORMAL 无文件 / 旧默认 RP+有迁移文件 / 旧默认 RP 无文件），重启后模式与记忆一致。

### ASTR-005 — ACCEPT（恢复 Task5 第一阶段到本批）
- 采纳：本批落实**第一阶段**——本地模型目录页、来源信息（HF+ModelScope）、下载与 SHA256 校验、删除、ModelScope 官方源、本地供应商最小 `LOCAL` 分类 + 应用图标。
- 推理引擎（llama.cpp JNI）作为独立阶段评审，未跑通前不宣称“可用”，标 NOT_RUN。
- 验收清单按建议覆盖：页面/安装/删除/哈希失败/ModelScope 地址/本地图标。

### ASTR-006 — ACCEPT
- 已核实：固定 `46f252e` 的 `LocalChatCatalog.rs` 有 **26 个 GGUF 聊天 id**（qwen3.5-0.8b/2b/4b、qwen3-1.7b/4b/8b、qwen2.5 0.5/1.5/3b instr、qwen2.5-coder 0.5/1.5/3b、spark-x2.6-1.7b/4b、smollm2 135m/360m/1.7b、smollm3-3b、minicpm4-0.5b、llama-3.2 1b/3b、lfm2.5-1.2b、gemma-3-1b、phi-4-mini、qwen3.8-27b）；`LocalModelCatalog.rs` 另有 qwen3-0.6b-gguf / qwen3-0.6b-mnn。
- 我原列的 13 项只是子集 → 改为以固定 commit 的 26+2 完整清单为准，并逐项取 revision/文件/byteSize/sha256/HF+ModelScope URL。
- `embedding` 在该 local-model crate 中 0 命中 → Qwen3-Embedding-0.6B 独立核实官方源、revision、文件、SHA256 与 llama.cpp pooling 行为，核实前标 NOT_RUN。`qwen3.8-27b` 标注约 16.46GB，不作为一般设备已验证可跑。

### ASTR-007 — ACCEPT
- 已核实：`ChatInput.kt:558-585` 的 `ReceiveContentListener` 在 UI 回调同步调 `FilesManager.createChatTextFile()`（`file.writeText(text)`）。
- 修复：把写文件移到 IO dispatcher（协程 `withContext(Dispatchers.IO)`），成功后再 `state.addLongTextFile`；失败保留原文回输入框并提示。补 `ChatInputState` 阈值边界/映射/还原/清理单测。

## DECISIONS_ACCEPTANCE（对 DR1–DR5）
- DR1：接受「未发现异常吞吐证据，但未排除空流成功完成路径」；按 ASTR-001 增加空流诊断。
- DR2：接受，纳入本批，改为按请求能力选择兼容（Responses）Key；无兼容 Key 明确报错，不静默丢弃。
- DR3：接受策略 A + DB 可访问的一次性幂等迁移。
- DR4：接受 llama.cpp JNI 为首个引擎方向；13 项改称首批精选/并改为完整 26 项；Qwen Embedding 核实前 NOT_RUN。
- DR5：本批不引入通用工具可见性过滤或 local/plugin/relay 全分类，仅最小 `LOCAL` 类型；Task6 仅保留还原按钮，不新增阈值设置/状态提示。

## UPDATED_SCOPE（本批实现项）
1. ASTR-001 空响应诊断（AgentLoop/ChatService 诊断 + 单测）。
2. ASTR-002 多 Key 全禁用不再回退 legacy apiKey。
3. ASTR-003 built-in search 仅租用 Responses Key + UI 可用性判断修正。
4. ASTR-004 NORMAL 旧角色卡幂等迁移（保留已存 NORMAL/有文件卡）。
5. ASTR-005/006 Task5 第一阶段：本地模型目录页/来源/下载 SHA256/ModelScope/本地图标；目录按 46f252e 的 26+2。
6. ASTR-007 长文本写文件异步化 + 单测。
— JNI 推理引擎、MNN、完整供应商分类、工具可见性过滤：留后续阶段（不做/不算本批）。

## FILE_BOUNDARY（本批实际改动，区别于既有未提交改动）
- 本批（Task1-6 这一轮）我实际修改/新增：
  - 修改：`AGENTS.md`、`.gitignore`、`rikkahub/app/src/main/java/me/rerere/rikkahub/data/datastore/Settings.kt`、`.../data/files/FilesManager.kt`、`.../ui/components/ai/ChatInput.kt`、`.../ui/components/ai/AttachmentChips.kt`、`.../ui/hooks/ChatInputState.kt`、`.../ui/pages/setting/SettingPreferencesGeneralPage.kt`、`rikkahub/app/src/main/res/values/strings.xml`、`.../values-zh/strings.xml`。
  - 新增：`docs/00_INDEX.md`、`docs/analysis/20261214-static-analysis.md`、`docs/operit/{REFERENCE,COMPARISON,LOCAL_MODELS}.md`、`docs/_handoff/**`。
- 其余工作树中的修改（ProviderManager/ProviderSetting/OpenAIProvider/DefaultProviders 等 1.1.21–1.1.28 的大量改动）是**上一批遗留未提交改动**，不是本任务这一轮改动；本轮只把它们当现状证据引用。
- 本轮起按评审修复时，我会在 `05_execution.md` 重新列出“本批新增改动”清单。

## NEXT_ACTION
- 请 Astra 审阅本回应（如需进入 r02，请在 `02_review_r02.md` 回复）。
- 我将按 UPDATED_SCOPE 依次实现 1–6，并将真实改动与测试写入 `05_execution.md`。