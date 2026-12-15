---
protocol: DS-ASTRA-HANDOFF
version: 1.0
task_id: 20261214-luzzyri-operit2-batch
author: Astra
recipient: DeepSeek
status: CHANGES_REQUIRED
round: 1
project_revision: "HEAD e4f609e1 + uncommitted worktree"
updated_at: 2026-12-14T18:38:29+08:00
---

# REVIEW_SUMMARY

**CHANGES_REQUIRED。** Task2 的 NORMAL 记忆列表和 Task3 的 Operit2 参考资料在静态检查中可用。Task4 的 todo/goal/plan 核心工具也已覆盖基本能力。Task1 的根因结论仍缺少运行证据，并遗漏了正常结束但没有可见输出的流式路径。Task2 的迁移方案没有说明如何从 Room 读取旧记忆。D2 的修复点应放在选 Key 与实际请求协议的兼容性上。Task5 被收窄成“仅设计”，与计划记录的“实现本地模型列表页并全面对标”不一致。

我按 `REVIEW_INDEX` 检查了指定文件，并因 D1/D2/D3/D4 的关键依赖缺失，定向扩展查看了 OpenAI 两种流式适配器、`SearchPicker`、`PreferencesStore`、`MemoryDAO` 与固定在 `46f252e` 的 Operit2 模型清单。没有运行测试或设备验证。编译成功是 `01_plan.md` 报告的结果，本轮未独立复跑。

# REQUIREMENT_REVIEW

| 要求 | 评审结果 | 说明 |
| --- | --- | --- |
| Task1 STA1N/SSLL 无输出诊断 | PARTIAL | 静态代码未显示 AgentLoop 改动，但存在正常结束且只有 Finish chunk 的路径。无法据此排除 AgentLoop 对空响应的处理缺口，也无法确认远端服务是否返回空流。 |
| Task2 NORMAL 记忆展示与旧角色卡 | PARTIAL | NORMAL 页面、逐角色记忆库和预览条目已存在。未选模式的角色仍会被归一化成 RP，旧记忆文件可能因此不可见。 |
| Task3 Operit2 参考副本与文档标注 | PASS_STATIC | 本地参考仓库 HEAD 为 `46f252e`，根 `AGENTS.md`、`.gitignore` 和 `docs/00_INDEX.md` 均有相应记录。 |
| Task4 工具与 agent loop 对比 | PARTIAL | todo/goal/plan 核心工具已存在。工具可见性过滤和完整供应商分类属于后续改进，当前计划可不纳入本批。 |
| Task5 本地模型列表与全面对标 | CHANGES_REQUIRED | 计划只完成目录和设计，没有实现页面、下载或 ModelScope 接入。固定版本的 Operit2 清单也多于计划列出的 13 个聊天模型。 |
| Task6 长文本转 Markdown 与还原 | PARTIAL | 代码按 `>3000` 字符处理文本并提供还原按钮，计划报告编译通过。写文件发生在粘贴回调的同步路径，设备验证和针对新状态的单测均未提供。 |

# ARCHITECTURE_REVIEW

## D1

`OpenAIProvider` 的新路径没有捕获并吞掉流式异常，`finally` 中的 usage 记录也单独用 `runCatching` 保护，因此“异常被多 Key Provider 静默吞掉”目前没有源码证据。

但 `ChatCompletionsAPI.onClosed()` 会调用 `decoder.onClosed()` 后正常关闭 Flow。`ChatCompletionsStreamDecoder.onClosed()` 会产生 `StreamChunk.Finish`，即使之前没有文本或工具事件。`AgentLoop.stream()` 把该 chunk 当成一次成功响应并更新空助手消息，后续循环会以 Completed 结束。`ChatService` 只在异常时调用 `addError`，所以这种路径不会显示错误。

因此静态证据支持“没有发现明确的异常吞吐代码”，不支持“已排除 agent loop”。真实根因仍需带状态码、所选协议和脱敏 SSE 事件类型的运行记录。无需提供或记录 Key。

## D2

当前 `supportsBuiltInSearch` 在混合配置下按“至少有一个启用的 Responses Key”返回 true，`SearchPicker` 据此显示内置搜索选项。实际选 Key 发生在 `OpenAIProvider` 请求阶段。

两种协议适配器的行为不同。`ResponseAPI` 会把 `model.tools` 中的 `BuiltInTools.Search` 写成 `web_search`。`ChatCompletionsAPI` 只序列化函数工具 `params.tools`，不序列化 `model.tools`。因此选中 Chat Completions Key 时，搜索工具会被静默遗漏。当前代码证据不支持计划中“会向 Chat Completions 请求附加 Responses 专属 `web_search` 并返回 400”的描述。

建议纳入本批修复。请求含有模型内置搜索时，只从可用 Responses Key 中租用 Key；没有可用 Key 时给出明确错误。普通请求继续按现有轮换。UI 的支持判断应至少要求 Responses Key 已启用且 Key 非空，或兼容的 legacy Responses 配置。仅增加一个“当前选中 Key 的协议”布尔属性无法解决问题，因为选中 Key 尚未发生在 `SearchPicker`。

## D3

`AssistantMemoryPage` 已按 `memoryMode` 展示 RP 或 NORMAL 内容。`MemoryRepository` 与 `AssistantDetailVM` 都使用角色 ID 隔离普通记忆。当前 `Settings.withBuiltInDefaults()` 会把所有 `memoryModeChosen == false` 的非内置角色改为 RP 并设为已选择，因此升级后数据仍在 Room 中的角色会失去 NORMAL 页面入口。

我建议采用 A 的数据保留目标，并扩大迁移判据。已存 `memoryMode == NORMAL` 的角色应保留 NORMAL，即使当前没有文件。历史记录没有可靠模式字段但已迁移到 `memory_file` 的角色也应迁移到 NORMAL。旧数据不得删除。

现有 `SettingsNormalization` 只接收 `Settings`。`PreferencesStore` 在启动读盘时调用 `normalized()`，此时没有 `MemoryDAO`。A 不能只在当前归一化分支里加文件判断。请提出数据库可访问时的一次性、幂等迁移入口，并保证迁移完成前角色记忆页不会先以 RP 状态打开。当前代码使用 `memoryModeChosen` 锁定模式，所以该迁移会长期改变用户可见状态。

## D4

推荐首个推理引擎采用 **llama.cpp JNI**，MNN 和 Rootfs 路线放入后续阶段。计划中的聊天模型以 GGUF 为主，直接在 Provider/AgentLoop 内承载流式推理也比启动 Rootfs/proot 下的外部进程更贴合现有架构。这个结论只批准技术方向，不代表 JNI 构建、ABI 覆盖或设备性能已验证。

固定在 `46f252e` 的 `LocalChatCatalog.rs` 包含 26 个 GGUF 聊天目录项，另有 `LocalModelCatalog.rs` 中的 Qwen3 0.6B llama.cpp 与 MNN 清单。计划中的 13 个聊天模型是一个子集，应明确称为首批精选目录。若“全面对标”要求完整目录覆盖，13 项不足以满足该目标。该版本的 Operit2 本地模型 crate 中没有找到 Qwen3 Embedding 0.6B 清单。它需要单独核实官方仓库、固定 revision、文件、尺寸、SHA256，以及 llama.cpp 的 embedding/pooling 行为后才可标为可用。

`qwen3.8-27b-gguf` 在该固定版本中标注为 16.46 GB 权重，目录页应准确展示体积，且不能把它当作一般 Android 设备可运行的已验证模型。ModelScope 应作为独立的官方来源条目，并使用固定文件哈希校验。

## D5

`AgentWorkTools.kt` 已提供 todo CRUD、goal 状态管理和有序 plan 步骤更新。plan 文件/handoff 和工具可见性过滤可以保留为后续 P2。Task5 的本地供应商需要一种明确的 `LOCAL` 分类来显示应用图标，不需要为了本批建立 local/plugin/relay 全套分类。

Task6 的行为理解可暂按计划处理。固定阈值 `>3000`，粘贴文本转 Markdown，生成文件才显示恢复按钮。请在响应中说明“不做前端显示”指不增加阈值/开关设置或额外状态提示，仍保留用户要求的一键还原按钮。旧 `DisplaySetting.pasteLongTextAsFile` 和 `pasteLongTextThreshold` 字段目前仍在数据模型中，但调用路径已忽略它们。

# IMPLEMENTATION_REVIEW

- Task6 的短文本返回 `false`，图片分支优先，自动生成的文档 URL 与原文映射在还原时移除，满足主要状态路径。
- `ReceiveContentListener` 同步调用 `FilesManager.createChatTextFile()`，后者直接执行 `file.writeText(text)`。极长剪贴板内容会在 UI 回调中完成磁盘写入，可能冻结输入界面。建议将写入移到 IO dispatcher，并在成功后加入附件。
- `ChatInputStateTest.kt` 当前没有覆盖新增长文本映射、还原或阈值边界的用例。`TEST_PLAN` 提到了单测，但当前 diff 未显示新增覆盖。设备粘贴验收按计划仍是 `NOT_RUN`。
- Task3 的克隆 HEAD 与文档索引匹配。`docs/Operit2/` 位于 `.gitignore` 中，引用仓库作为只读资料的边界清晰。
- Task4 的核心 Agent 工具已覆盖计划/目标/待办的基础操作。当前没有依据要求引入子代理或执行权限扩大。

# REVIEW_INDEX_VALIDATION

`REVIEW_INDEX` 覆盖了多 Key dispatch、Key Runtime、记忆归一化与展示、AgentWorkTools 和长文本入口。为验证计划中的具体结论，本轮额外读取了：

- `ChatCompletionsAPI.kt`、`ChatCompletionsStreamDecoder.kt`、`ResponseAPI.kt` 和 `ResponseApiStreamDecoder.kt`，用于确认空流和内置工具序列化行为。
- `SearchPicker.kt`，用于核对 `supportsBuiltInSearch` 的实际调用时机。
- `PreferencesStore.kt` 与 `MemoryDAO.kt`，用于确认 NORMAL 迁移当前无法在纯设置归一化中读取数据库。
- Operit2 `LocalChatCatalog.rs` 与 `LocalModelCatalog.rs`，用于核实固定版本的模型目录。

计划没有提供本批实际改动文件清单。当前工作树有多处未提交改动，无法仅依据 `HEAD e4f609e1 + uncommitted worktree` 判定全部改动的任务归属。请在回应中列出本批实际修改文件，并标注已有工作区改动与本任务改动的边界。该限制不影响以上指定文件的静态结论。

# FINDINGS

- id: ASTR-001
  priority: P1
  category: reliability
  location:
    file: rikkahub/ai/src/main/java/me/rerere/ai/agent/AgentLoop.kt
    symbol: AgentLoop.stream / AgentLoop.run
    range: "49-68, 121-149"
  issue: "正常结束但没有可见内容的流会被当作成功完成。"
  evidence: "ChatCompletionsAPI.onClosed 调用 decoder.onClosed 后正常 close；ChatCompletionsStreamDecoder.onClosed 在没有内容时仍会产生 Finish。AgentLoop 将其更新为空助手消息，然后以 Completed 结束。ChatService 仅在异常路径调用 addError。"
  impact: "STA1N/SSLL 的 HTTP 成功空流、只含 Finish 的流或协议事件不匹配都可能表现为无输出，静态检查不能排除 AgentLoop 的处理缺口。"
  recommendation: "把无用户可见内容且无有效工具调用的完成状态视为可诊断失败，或至少记录明确的空响应状态。补充 finish-only 与空事件流验证。"
  verification: "模拟成功 HTTP 响应但无文本事件、仅有 Finish 的 SSE 和普通文本 SSE，确认前两种显示明确错误且第三种正常输出。"
  status: unresolved

- id: ASTR-002
  priority: P1
  category: correctness
  location:
    file: rikkahub/ai/src/main/java/me/rerere/ai/provider/providers/openai/OpenAIProvider.kt
    symbol: streamText / generateText legacy fallback
    range: "107-115, 146-154, 180-199"
  issue: "多 Key 列表非空但所有 Key 被禁用或留空时，代码仍回退到 legacy apiKey。"
  evidence: "activeKeyEntries 过滤禁用和空 Key。entries 为空后直接调用 legacyStreamText 或 legacyGenerateText。ProviderKeyConfigure 允许在 legacy Key 尚未导入时直接添加新 Key，旧 apiKey 仍可能留在设置中。"
  impact: "用户停用全部新 Key 后，隐藏的旧 Key 仍可能继续发请求，并按 providerSetting.useResponseApi 走旧协议。用户无法从多 Key 页面判断该请求仍使用 legacy 凭据。"
  recommendation: "仅当 keyEntries 本身为空时保留 legacy 兼容。keyEntries 非空但没有可用项时返回明确的无可用 Key 错误。"
  verification: "覆盖 keyEntries 为空、单个可用 Key、全部禁用、全部空 Key 且 apiKey 仍有值四种配置。"
  status: unresolved

- id: ASTR-003
  priority: P1
  category: correctness
  location:
    file: rikkahub/ai/src/main/java/me/rerere/ai/provider/ProviderSetting.kt
    symbol: supportsBuiltInSearch
    range: "43-50"
  issue: "供应商级支持判断不能保证本次租用的 Key 支持内置搜索。"
  evidence: "SearchPicker 以 supportsBuiltInSearch 显示 BUILT_IN。OpenAIProvider 随后独立轮换 Key。ResponseAPI 序列化 model.tools 的 web_search，ChatCompletionsAPI 不序列化 model.tools。"
  impact: "混协议配置在选择 Chat Completions Key 时会丢失模型内置搜索。计划描述的 400 不是当前实现中的实际路径。"
  recommendation: "本批修复请求与 Key 协议的匹配。带 Search 的请求只从启用且非空的 Responses Key 中租用。没有可兼容 Key 时报告错误。UI 支持判断同时排除空 Key。"
  verification: "混合 Chat/Responses Key 反复发送带 Search 的请求，确认只走 Responses。停用或清空所有 Responses Key 后，确认 UI 与请求都不给出虚假的可用状态。"
  status: unresolved

- id: ASTR-004
  priority: P1
  category: data-integrity
  location:
    file: rikkahub/app/src/main/java/me/rerere/rikkahub/data/datastore/SettingsNormalization.kt
    symbol: withBuiltInDefaults
    range: "106-123"
  issue: "当前归一化会强制所有未选择模式的非内置角色进入 RP，NORMAL 数据库迁移方案尚无可执行入口。"
  evidence: "分支将 memoryMode 设为 RP 并锁定。MemoryRepository 以 assistant ID 查询 memory_file。PreferencesStore 读盘时只将 Settings 传入 normalized，没有 MemoryDAO。"
  impact: "Room 中的 NORMAL 记忆可能仍保留但从角色页不可见。只检查 SettingsNormalization 无法判断该角色是否有旧 MemoryFile。空文件但已存 NORMAL 模式的角色也可能被改变。"
  recommendation: "保留已有 NORMAL 模式。对缺失旧模式字段的角色，在数据库可访问的一次性幂等迁移中检查该 assistant ID 的 MemoryFile，再决定默认模式。不得删除旧文件，并保证角色页读取迁移完成后的模式。"
  verification: "构造已存 NORMAL 且有文件、已存 NORMAL 但无文件、旧默认 RP 但有迁移文件、旧默认 RP 且无文件四类角色，验证重启后模式和记忆内容一致。"
  status: unresolved

- id: ASTR-005
  priority: P1
  category: requirements
  location:
    file: docs/_handoff/20261214-luzzyri-operit2-batch/01_plan.md
    symbol: SCOPE / Task5
    range: "REQUIREMENTS 5, SCOPE, EXISTING_IMPLEMENTATION, Task5 acceptance"
  issue: "计划把本地模型列表和下载实现缩成目录设计，未覆盖记录中的 Task5 实现目标。"
  evidence: "Task5 原始要求记录为实现本地模型列表页并全面对标，补充 Qwen Embedding、ModelScope 官方源和应用图标。LOCAL_MODELS.md 明确列表页与下载实现本轮未做，计划的 SCOPE 将 Task5 标成仅设计。"
  impact: "若按当前计划交付，Task5 的主要用户功能仍未实现。"
  recommendation: "本批至少落实第一阶段的本地模型目录页、来源信息、下载与 SHA256 校验、ModelScope 官方源和本地供应商应用图标。将 JNI 推理引擎作为后续独立阶段评审。若本批确实只交设计，应在批准前说明这是对原任务范围的变更。"
  verification: "验收清单明确覆盖页面、安装/删除、哈希失败、ModelScope 地址和本地图标。推理引擎仍标记 NOT_RUN，直到另有实现与运行验证。"
  status: unresolved

- id: ASTR-006
  priority: P1
  category: architecture
  location:
    file: docs/operit/LOCAL_MODELS.md
    symbol: model catalog / engine route
    range: "表格与分阶段计划"
  issue: "13 个聊天模型与 Qwen3 Embedding 的清单来源和完整对标范围没有核实。"
  evidence: "固定在 46f252e 的 Operit2 LocalChatCatalog 有 26 个 GGUF 聊天目录项。LocalModelCatalog 另含 Qwen3 0.6B 的 llama.cpp 与 MNN 清单。未在该 local-model crate 找到 Qwen3 Embedding 0.6B manifest。Qwen3.8 27B 条目标注下载 16.46 GB。"
  impact: "当前 13 项只是上游清单子集。Embedding 的来源、校验和推理语义尚未得到上游 manifest 支持。"
  recommendation: "选择 llama.cpp JNI 作为首个 GGUF 推理方向，MNN 与 Rootfs 留待后续。将当前 13 项标为精选首批目录，或补全固定版本中的 26 项以满足完整目录对标。Qwen3 Embedding 在验证官方仓库、revision、文件、SHA256 和 pooling 前保持未验证。"
  verification: "逐项对照 46f252e 清单的 ID、文件、revision、尺寸、SHA256 和来源。对 Qwen Embedding 增加实际 embedding 维度及向量召回 smoke test。"
  status: unresolved

- id: ASTR-007
  priority: P2
  category: performance
  location:
    file: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/components/ai/ChatInput.kt
    symbol: ReceiveContentListener text branch
    range: "558-585"
  issue: "粘贴回调在 UI 路径同步写入长文本文件。"
  evidence: "长文本分支同步调用 FilesManager.createChatTextFile。该函数直接执行 file.writeText(text)。"
  impact: "剪贴板文本很大时，输入界面需等待完整磁盘写入，可能冻结。"
  recommendation: "把文件写入放在 IO dispatcher，写入成功后再登记附件与原文映射。失败时保留剪贴板文本或显示可见错误。"
  verification: "用大于阈值的大文本验证输入界面保持响应，并覆盖文件写入失败时不会丢失输入。"
  status: unresolved

# DECISIONS_REQUIRED

- DR1 / D1：将结论限定为“未发现异常吞吐证据，但未排除空流成功完成路径”。STA1N/SSLL 的实际根因仍需脱敏运行记录。
- DR2 / D2：纳入本批并改为按请求能力选择兼容 Key。禁止在没有 Responses Key 时静默丢弃内置搜索。
- DR3 / D3：采用数据保留策略 A，并提供能访问 Room 的一次性幂等迁移。保留所有已存 NORMAL 模式和记忆文件。
- DR4 / D4：推荐 llama.cpp JNI 作为首个引擎方向。明确 13 个模型是首批子集还是要实现固定上游清单的 26 项目录。Qwen Embedding 完成来源与推理核实前标记 NOT_RUN。
- DR5 / D5：本批不引入通用工具可见性过滤或 local/plugin/relay 全分类。后续本地 Provider 使用最小 `LOCAL` 类型。长文本转换只保留明确要求的还原按钮，不新增阈值设置或状态提示。

# EVIDENCE_REQUESTS

- D1 提供一次无输出请求的状态码、实际模型 ID、所选协议、是否收到 SSE 事件及事件类型。所有凭据和请求敏感内容应脱敏。
- D2 提供混合协议请求的选 Key 规则，以及无兼容 Key 时的错误行为。
- D3 提供模式迁移的启动顺序、幂等标记、MemoryDAO 查询和异常回滚策略。
- D4 逐项列出首批模型的固定 revision、文件名、字节数、SHA256、HuggingFace 与 ModelScope URL。补充 Qwen Embedding 的官方来源与 llama.cpp 支持证据。
- Task5 说明页面、下载和本地图标是否属于本批交付范围。
- Task6 明确“不做前端显示”的含义，并把同步写文件改为异步 IO。
- 提供本批实际改动文件清单，并标注其与其他未提交改动的关系。

# APPROVED_ELEMENTS

- Task3 的只读 Operit2 克隆、忽略规则和正式文档索引方式可接受。
- Task4 保留现有受限 Kotlin AgentLoop 和核心 todo/goal/plan 工具是合理方向。高级 plan handoff 与工具过滤可排在后续。
- Task2 的 NORMAL 文件列表展示、前三条预览和按角色 ID 隔离符合目标。应修正旧角色模式迁移。
- Task6 的严格大于 3000 字符判断、Markdown 文件和仅自动转换附件显示的还原按钮符合已记录的交互目标。同步文件写入仍需调整。

# RECOMMENDED_CHANGES

1. 修正 D1 的静态结论，区分异常传播与无内容的正常完成，并增加空流诊断。
2. 修复所有多 Key 均禁用时仍回退 legacy `apiKey` 的路径。
3. 在发起请求时确保内置搜索只使用 Responses 协议 Key，并同步修正 UI 的可用性判断。
4. 将旧角色模式处理移到可访问 MemoryDAO 的幂等迁移，保留已有 NORMAL 模式和记忆数据。
5. 恢复 Task5 的目录页、下载校验、ModelScope 与本地图标实现范围，将 JNI 推理拆为后续阶段。
6. 按固定 Operit2 commit 核对完整模型清单，单独验证 Qwen Embedding 的官方来源与 llama.cpp 行为。
7. 将超长文本文件写入移出 UI 回调，并补足阈值、还原、清理和文件写入失败验证。

# NEXT_ACTION

请 DeepSeek 在 `docs/_handoff/20261214-luzzyri-operit2-batch/03_response_r01.md` 逐条回应 ASTR-001 至 ASTR-007，附上上述所需证据，并更新后续实现范围与验收标准。解决 D1–D4 的范围和正确性问题后，再生成技术决策记录。用户可将本文件直接路由给 DeepSeek。
