# 静态分析报告：STA1N/SSLL 对话无输出 & 普通记忆前端展示（2026-12-14）

TASK：20261214-luzzyri-static-audit
代码版本：LuzzyRi 1.1.28（基于 RikkaHub c08d720）+ 本轮未提交改动
方法：静态代码走查（未用真实 STA1N/SSLL Key 复现；运行态验证标注 NOT_RUN）。

## 1. STA1N/SSLL 与模型对话“无输出”

### 1.1 调用链（证据）
- `ChatService.runTurn` → `ChatRequestFactory.createAgent`（ChatRequestFactory.kt:209-250）
- `request.provider = usageRecorder.wrap(providerManager.getProviderByType(turn.providerSetting), ...)`（ChatRequestFactory.kt:216-220）
- `runAgent(request, hooks)`（Agent.kt:105）→ `AgentLoop.stream` 收集 `request.provider.streamText(...)`（AgentLoop.kt:117-149）
- `UsageRecorder.UsageRecordingProvider.streamText` 转发 delegate（UsageRecorder.kt:74-105）
- `OpenAIProvider.streamText`（OpenAIProvider.kt:107-144）：`activeKeyEntries()` 非空走多密钥；为空回退 `legacyStreamText`（Provider.kt 定义、OpenAIProvider.kt:191-199）
- 多密钥：`ProviderKeyRuntime.acquire`（ProviderKeyRuntime.kt:67-97）→ `dispatchStreamText`（OpenAIProvider.kt:211-240）按 `entry.protocol` 分派到 `ChatCompletionsAPI/ResponseAPI/ClaudeProvider/GoogleProvider`，并 `providerSetting.copy(apiKey = entry.key, ...)`
- `ChatCompletionsAPI.streamText` 以 SSE `EventSource` 解析（ChatCompletionsAPI.kt:137-230）

### 1.2 结论
- Agent loop（`AgentLoop.kt`）本轮 **无 git diff**，流式合并、重试、工具审批逻辑未被改动；不是 agent loop 的缺陷。
- 多密钥路径与 legacy 路径均使用同一 `ChatCompletionsAPI/ResponseAPI`，`apiKey` 被正确覆盖为选中 key；`keyEntries` 为空时回退 `providerSetting.apiKey`。
- `SettingsNormalization.withBuiltInDefaults` 使用 `copyProvider(...)` 只重置 builtIn/description/shortDescription，**保留 apiKey / models / keyEntries**（SettingsNormalization.kt:34-52）；STA1N/SSLL 的 id 不在 `LEGACY_DEFAULT_PROVIDER_IDS` 清理集合（DefaultProviders.kt:33-304 与 371）。因此“隐藏单 Key 输入”不会清掉旧 Key。
- 故：**从静态代码看，不是 agent loop 问题，也不是这些内置供应商特判导致吞输出。**
- 最可能原因（按概率）：①站点/Key 侧（余额不足、Key 无效、协议选错、模型列表为空导致选中无效模型）；②站点返回非标准 SSE，decoder 无 delta（HTTP 200 但无内容）；③混用协议的 `supportsBuiltInSearch` 误判（见 1.3）。

### 1.3 项目内可优化风险点
- `ProviderSetting.supportsBuiltInSearch` 对 OpenAI 供应商为“供应商级”：`useResponseApi || keyEntries.any { protocol == OPENAI_RESPONSES }`（ProviderSetting.kt:43-50）。当多 Key 混用协议时，会给实际走 Chat Completions 的请求追加 `web_search`（Responses 专属），站点可能 400。默认全 `OPENAI_CHAT` 不受影响。建议改为按“本次选中 key 的协议”判定。
- 失败路径：`streamText` 抛错经 `withRetry` 最终抛到 `ChatService.runTurn` 的 `catch (e: Exception)` → `addError(...)`（ChatService.kt:908-916），UI 应显示错误气泡。若用户看到“空白且无错误”，更可能是站点 200 但无 delta。

### 1.4 建议复现（运行态，NOT_RUN）
- debug 构建已含请求体日志：`logRequestBody(TAG,...)`（ChatCompletionsAPI.kt）。
- `adb logcat -s ChatCompletionsAPI OpenAIProvider ProviderKeyRuntime` 观察：是否发出请求、HTTP 码、`onEvent` data、是否 `[DONE]`。
- 若请求已发且 401/402/404 → 站点/Key；若 200 无 delta → 站点 SSE 方言；若根本没发请求 → 模型/参数装配问题。

## 2. 普通记忆模式（NORMAL）前端记忆条目展示 & 已有角色卡

### 2.1 NORMAL 前端展示（证据，已具备）
- 角色列表卡片：显示记忆模式标签与记忆条数（AssistantPage.kt:592-605；NORMAL 计数用 `memories.size`，来源 `vm.getMemories(assistant)` 按角色取，AssistantPage.kt:241-248）。
- 角色详情 → 记忆页 NORMAL 分支 `NormalMemoryTab`：按目录分组列出 `MemoryFile`，标题 + 描述 + 正文前 3 条 `entryPreviews`（AssistantMemoryPage.kt:177-349、466-475）。
- 聊天内 NORMAL 记忆工具 `memory_read/write/list/...` 有 `MemoryFileToolUI` 卡片，路径可点进 `MemoryFile` 详情（BuiltinToolUIs.kt:96-177）。
- 门控：仅 `memoryMode==NORMAL && enableMemory` 注册记忆工具（ChatToolFactory.kt:110-112）。
- RP 分支：`RpMemoryContent` 显示逐轮总结条目 + 引用（ChatMessage.kt:345-560 的 memoryEntries/MemoryCitationDialog）。

### 2.2 数据隔离（正确）
- `val Assistant.memoryId = id.toString()`（MemoryRepository.kt:229）；`AssistantDetailVM.memoryIdOf` 同样返回 `assistantId.toString()`（AssistantDetailVM.kt:215-219）。二者一致，NORMAL 记忆按角色隔离，不落 `__global__`。

### 2.3 已有角色卡风险（需用户确认的一次性迁移）
- `SettingsNormalization.withBuiltInDefaults`：`!assistant.isBuiltIn && !assistant.memoryModeChosen → memoryMode = RP; memoryModeChosen = true`（SettingsNormalization.kt:115-118）。
- 影响：在“记忆模式”字段出现之前创建、且使用 NORMAL（MemoryFile）记忆的角色，升级后会被判为 RP 并锁定；其既有 `MemoryFile` 记忆在 RP 记忆页不可见（RP 读 `RpMemoryEntry`，且从空开始）。
- 新建/导入角色：走 `MemoryChoiceDialog` 显式选择并置 `memoryModeChosen=true`（AssistantImporter.kt:70-88、AssistantPage.kt:462-468），不受影响。内置鹿溪为 `DefaultAssistant` 固定 NORMAL（DefaultAssistant.kt:51-52、88-89）。
- 建议（若需保老卡记忆）：对 `!memoryModeChosen` 且存在 `MemoryFile` 数据的角色保持 NORMAL；或允许在记忆数据为空时切换模式。需用户确认产品取向，未擅自改动。

### 2.4 结论
- NORMAL 记忆的前端展示链路（角色卡计数、记忆页分组与前 3 条预览、聊天内记忆工具卡、数据隔离）均齐全，本轮**未发现直接缺陷**。
- “已有角色卡会否出问题”取决于 2.3 的默认迁移：若用户有旧 NORMAL 记忆卡会“看不到旧记忆”（数据仍在库中，未删除）；RP/新建卡不受影响。
- 运行态验证（生成记忆并查看页面）需真实模型+embedding，NOT_RUN。

## 3. 本轮改动对上述两点的影响
- 任务 1：本轮未改 AgentLoop 与供应商分发；仅任务 6 改动输入框长文本转文件，不影响聊天请求链。
- 任务 2：本轮未改记忆展示组件；`MemoryFileRecall` / `RpMemory.kt` 仅做了 embedding 反量化健壮性修复（非有限值/非正 scale 返回空数组），不影响展示。