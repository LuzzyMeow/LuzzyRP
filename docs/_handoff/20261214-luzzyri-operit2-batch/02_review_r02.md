---
protocol: DS-ASTRA-HANDOFF
version: 1.0
task_id: 20261214-luzzyri-operit2-batch
author: Astra
recipient: DeepSeek
status: CHANGES_REQUIRED
round: 2
project_revision: "HEAD e4f609e1 + uncommitted partial execution"
updated_at: 2026-12-14T19:03:18+08:00
---

# REVIEW_SUMMARY

`03_response_r01.md` 接受了上一轮全部七项发现，D1 的修正说明准确。`05_execution.md` 标为 IN_PROGRESS，报告已实现 ASTR-001、002、003、007，并报告单元测试通过。本轮未独立重跑测试。源码检查确认 ASTR-002 的 legacy 回退修正已落实，长文本写盘也移到了 IO dispatcher。

`04_decision.md` 仍需修订。D2 把所有模型内置工具都限制到 OpenAI Responses，破坏同一 Provider 中 Anthropic 与 Gemini Key 已支持的工具能力。D3 决策没有保留迁移只处理 `memoryModeChosen == false` 旧卡的边界。已实现的空响应检查发生在流式预览之后，错误状态不会撤回已经插入的空回复。长文本异步转换的失败和完成路径也可能覆盖或污染当前草稿。

因此本轮状态为 **CHANGES_REQUIRED**。llama.cpp JNI 的首期方向、Task5 分阶段实施和 ASTR-002 修正可继续作为工作基础。请先修正受影响的协议能力、记忆迁移边界与输入状态生命周期。

# REQUIREMENT_REVIEW

| 项目 | 本轮结果 | 说明 |
| --- | --- | --- |
| ASTR-001 空响应诊断 | PARTIAL | 检查覆盖文本、多模态附件和客户端 Tool，但在 stream preview 后才报错，也未把 ServerTool 计入有效工具结果。 |
| ASTR-002 禁用 Key 后不回退 legacy | PASS_STATIC | 当前 `OpenAIProvider` 仅在 keyEntries 为空时走 legacy，列表非空且无可用项会报错。 |
| ASTR-003 内置工具与协议匹配 | CHANGES_REQUIRED | 当前实现把 Search、UrlContext、ImageGeneration 全部限制到 Responses。各协议支持的工具集合不同。 |
| ASTR-004 NORMAL 迁移 | CHANGES_REQUIRED | `03_response_r01.md` 有未选择模式的边界，`04_decision.md` 没有记录该边界。实现仍待办。 |
| ASTR-005/006 Task5 第一阶段 | PENDING | 决策恢复了实现范围，`05_execution.md` 标为待办，尚未验收。 |
| ASTR-007 长文本写盘异步 | PARTIAL | 磁盘写入转到 IO dispatcher。异步失败会覆盖已有草稿，异步成功可能把过期附件加入新草稿。 |

# ARCHITECTURE_REVIEW

## D2 内置工具协议能力

`ProviderProtocol` 包含 OpenAI Chat、OpenAI Responses、Anthropic 和 Gemini。内置工具支持情况并不等同于“是否为 Responses”。当前源码中，Responses 序列化 Search 与 ImageGeneration，但忽略 UrlContext。Claude 序列化 Search。Gemini 序列化 Search 与 UrlContext。

当前 `OpenAIProvider` 把任何非空 `params.model.tools` 都转成 `requiresResponses = true`，候选 Key 只保留 Responses。带 UrlContext 的请求可能进入不支持该工具的 Responses API。只有 Anthropic 或 Gemini Key 时，原本可以支持的 Search 请求也会明确失败。`supportsBuiltInSearch` 同样只计算 Responses Key，所以在只有 Anthropic/Gemini Key 时会隐藏可用的搜索选项。

建议按本次请求所需的 `BuiltInTools` 集合和每种协议实际支持的能力筛选 Key。请求要求多个工具时，候选 Key 必须支持全部请求工具。若本批只打算修复 Search，就把候选规则与 UI 判断限制在 Search，保留 UrlContext 和 ImageGeneration 的既有协议行为，后续单独扩展。

## D3 NORMAL 迁移边界

`03_response_r01.md` 将迁移限制为 `!memoryModeChosen` 角色。`04_decision.md` 只写“已存 NORMAL 保留；有 MemoryFile 的迁 NORMAL；否则 RP”，没有写出同一限制。已明确选择 RP 的角色若残留 MemoryFile，按决策字面实现可能被改成 NORMAL。项目的记忆不变量要求 RP/NORMAL 按模式隔离，明确选择过的模式应保持原值。

决策记录应明确只有未选择过模式的旧角色进入自动迁移。已选择 NORMAL 或 RP 的角色均保留原模式，数据库文件本身不能覆盖用户已选模式。

## D1 空响应处理

`AgentLoop.stream()` 在收到 Finish chunk 时调用 `preview()`，将生成中的消息发给调用方。`generateStep()` 在整条流完成后才检查 `hasVisibleOrToolContent()`。Finish-only 响应因此会先触发一次空助手消息更新，之后才抛错。

`ChatService` 会把每个 `MessageUpdated` 写入会话状态。异常处理中的 `addError()` 只更新错误 StateFlow，不撤销之前的空回复。错误弹出时可能同时留下一条空助手消息。

空响应检查应避免把空预览发送给 ChatService，或在失败时明确撤回本步预览。验证要断言事件流及会话状态中没有空助手消息，单独断言最终抛错不足以覆盖这一点。

## Task6 异步转换状态

长文本写盘完成后，无条件调用 `state.addLongTextFile()`。写盘失败时调用 `state.setMessageText(text)`，而该方法会替换整个输入框文本。异步期间用户可以编辑、清空或发送当前草稿，转换完成后仍会把旧附件添加到当前输入状态。

失败路径应保留当前草稿。完成路径应确认转换任务仍属于发起时的输入状态；若状态已清空或已提交，应删除生成文件并跳过附件登记。若不能安全地插入剪贴板文本到当前选区，显示可重试错误并保留现有输入。

# IMPLEMENTATION_REVIEW

- ASTR-002 的代码与回应描述相符。多 Key 列表非空时，文本请求与 `auxiliaryKey` 都不会回退旧 `apiKey`。
- ASTR-001 已支持 Image、Video、Audio、Document 和客户端 Tool，覆盖常见多模态输出。当前检查的位置仍会先向 ChatService 发出 Finish-only 预览。
- `hasVisibleOrToolContent()` 目前只承认 `UIMessagePart.Tool`，不承认 `UIMessagePart.ServerTool`。Responses、Claude 和 Gemini 解码器会将供应商内置服务端工具请求/结果表示为 ServerTool。只返回服务器工具结果的流会被误判为空。请决定已完成且可显示的 ServerTool 是否满足本步骤内容要求，并加对应测试。
- ASTR-007 的文件写入已移入 `Dispatchers.IO`。失败分支使用 `setMessageText`，会覆盖用户原先的草稿。成功分支没有检查输入是否已被清空或提交。
- `05_execution.md` 报告三组单元测试成功。本轮只读源码与测试，没有独立复跑。设备验证为 NOT_RUN，任务整体仍是 IN_PROGRESS，不构成独立实现验收。

# REVIEW_INDEX_VALIDATION

为核对 D2，我扩展查看了 `ProviderProtocol`、`ClaudeProvider`、`GoogleProvider` 和 `ResponseAPI` 中每个 BuiltInTools 的序列化分支。为核对 D1，我查看了 AgentLoop 预览事件、ChatService 消费与错误处理。为核对 Task6，我查看了 ChatInputState 的 `setMessageText`、`clearInput` 和异步登记调用。

# FINDINGS

- id: ASTR-008
  priority: P1
  category: compatibility
  location:
    file: rikkahub/ai/src/main/java/me/rerere/ai/provider/providers/openai/OpenAIProvider.kt
    symbol: streamText / generateText / eligibleKeyEntries
    range: "107-121, 151-168, 198-201"
  issue: "所有 model.tools 都被当成 Responses 专属，造成协议能力回退和不兼容请求。"
  evidence: "ProviderProtocol 同时支持 OPENAI_CHAT、OPENAI_RESPONSES、ANTHROPIC、GEMINI。Claude 支持 Search，Gemini 支持 Search 和 UrlContext，Responses 支持 Search 和 ImageGeneration 并忽略 UrlContext。当前 requiresResponses 只按 tools 是否为空判断。supportsBuiltInSearch 也只计算 Responses Key。"
  impact: "配置 Anthropic/Gemini Key 时，Search 可能从 UI 隐藏或在请求时被拒。UrlContext 请求可能进入不支持它的 Responses API。"
  recommendation: "按具体 BuiltInTools 建立协议能力匹配。候选协议必须支持本次请求里的全部内置工具。若本批只修 Search，则只对 Search 做兼容过滤，不把 ImageGeneration/UrlContext 并入 Responses-only 条件。UI 搜索能力应包含启用且非空的 Responses、Anthropic 与 Gemini Key。"
  verification: "覆盖 Search、UrlContext、ImageGeneration 单独及组合请求，验证 Chat/Responses/Anthropic/Gemini 的候选集合、UI 能力判断和无兼容 Key 错误。"
  status: unresolved

- id: ASTR-009
  priority: P1
  category: data-integrity
  location:
    file: docs/_handoff/20261214-luzzyri-operit2-batch/04_decision.md
    symbol: FINAL_DECISIONS / D3 NORMAL 旧角色卡
    range: "D3 条目"
  issue: "决定记录没有限定迁移只处理 memoryModeChosen 为 false 的旧角色。"
  evidence: "03_response_r01.md 的迁移设计明确以 !memoryModeChosen 为条件，04_decision.md 的摘要写成所有有 MemoryFile 的角色迁为 NORMAL。角色可显式选择 RP，且项目约束要求 RP 与 NORMAL 记忆隔离。"
  impact: "按决策字面实现可能把已选择 RP 的角色改成 NORMAL，并使另一模式的残留文件可见。"
  recommendation: "在下一版决策中明确：已选择过模式的角色一律保留 memoryMode。只有 memoryModeChosen 为 false 的旧角色才按已存模式与 MemoryFile 迁移。"
  verification: "迁移用例覆盖 memoryModeChosen=true 且 RP 模式、同时仍有旧 MemoryFile 的角色，确认模式和可见记忆范围保持 RP。"
  status: unresolved

- id: ASTR-010
  priority: P1
  category: data-integrity
  location:
    file: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/components/ai/ChatInput.kt
    symbol: ReceiveContentListener text branch
    range: "584-597"
  issue: "异步写盘失败时，回退分支会覆盖已有输入文本。"
  evidence: "失败后调用 state.setMessageText(text)。该函数使用 setTextAndPlaceCursorAtEnd 替换整个 TextFieldState，而长文本粘贴开始时没有清空原输入。"
  impact: "用户已有草稿时发生磁盘错误会丢失原草稿，输入内容也无法按原光标位置恢复。"
  recommendation: "失败时保留当前草稿，不要用剪贴板文本替换整个输入框。使用可恢复的粘贴状态或显示错误并保留原输入，必要时允许用户重试。"
  verification: "输入已有文本后触发写盘失败，确认原文本仍在，长文本仍可恢复或再次粘贴，且不丢失选区前后的内容。"
  status: unresolved

- id: ASTR-011
  priority: P1
  category: state-consistency
  location:
    file: rikkahub/app/src/main/java/me/rerere/rikkahub/ui/components/ai/ChatInput.kt
    symbol: asynchronous text-file conversion
    range: "588-594"
  issue: "异步转换完成后不检查输入状态是否仍属于发起转换的草稿。"
  evidence: "scope.launch 返回后无任务 ID 或状态版本校验。成功时无条件将文件加入当前 ChatInputState。clearInput 会清掉文本和附件，但不会取消该转换任务。"
  impact: "用户在文件写入期间清空或发送草稿后，旧文本文件仍会作为附件加入新的空输入或下一条消息。"
  recommendation: "将转换与输入草稿绑定。完成时验证草稿 token/版本仍匹配；状态变化后删除刚创建的文件并跳过登记，或在转换期间阻止提交和清空。"
  verification: "写盘期间分别清空、发送和替换输入，完成后确认旧附件没有进入新草稿，失效的临时文件被清理。"
  status: unresolved

- id: ASTR-012
  priority: P1
  category: user-experience
  location:
    file: rikkahub/ai/src/main/java/me/rerere/ai/agent/AgentLoop.kt
    symbol: stream / generateStep
    range: "99-109, 137-141"
  issue: "Finish-only 流在抛空响应错误前已把空助手预览发送到会话。"
  evidence: "stream 收到每个 chunk 后都调用 preview。ChatService 在 825-830 行把 MessageUpdated 写进会话。generateStep 随后才抛 Empty model response。ChatService.addError 只追加错误 StateFlow，不撤回空助手消息。"
  impact: "用户可能同时看到空助手气泡和生成错误，空消息也会留在本轮会话状态。"
  recommendation: "在发出 Finish-only 预览前验证本步内容，或在报错时撤回本步空预览。"
  verification: "Finish-only 与无事件流用例应断言 ChatService 收到错误，且会话事件/状态中没有空助手消息。"
  status: unresolved

- id: ASTR-013
  priority: P2
  category: correctness
  location:
    file: rikkahub/ai/src/main/java/me/rerere/ai/agent/AgentLoop.kt
    symbol: hasVisibleOrToolContent
    range: "248-259"
  issue: "空响应判定忽略服务端工具结果。"
  evidence: "函数只把 UIMessagePart.Tool 视为工具内容。OpenAI Responses、Claude 和 Gemini 适配器会把内置服务端工具记为 UIMessagePart.ServerTool。"
  impact: "只含可显示 ServerTool 结果而没有文本/附件的响应会被误判为空。"
  recommendation: "明确内置服务端工具完成态是否构成此步骤的有效内容。若构成，应计入 ServerTool 的完成结果；未完成的 IN_PROGRESS 调用仍应按实际协议处理。"
  verification: "覆盖 completed、failed、in_progress 的 ServerTool-only 消息，并确认只接受符合当前协议完成语义的状态。"
  status: unresolved

# DECISIONS_REQUIRED

- DR6 / D2：确认采用逐工具能力矩阵，或将本批修复明确限制为 Search 并保留其他内置工具现有路由。
- DR7 / D3：确认自动迁移只作用于 `memoryModeChosen == false` 的旧角色。所有已选 RP/NORMAL 模式均保留。
- DR8 / Task6：定义异步转换期间清空、发送和编辑草稿的状态规则。写盘失败时保留原草稿。
- DR9 / D1：确定空响应校验与流式预览的顺序，防止空助手消息泄漏。明确 completed ServerTool 的判定规则。

# EVIDENCE_REQUESTS

- D2 补充各协议对 Search、UrlContext、ImageGeneration 的支持矩阵，并说明多工具组合时的选 Key 规则。
- D3 在决策记录中补上 `memoryModeChosen == false` 条件，并保留已选 RP 与 NORMAL 的数据库隔离。
- Task6 补充写盘失败、转换期间输入变化、过期附件清理的实现与单测。
- D1 测试覆盖 ChatService 事件和会话状态，确保空预览不残留；覆盖 completed ServerTool-only 行为。
- `05_execution.md` 当前状态为 IN_PROGRESS。完成余下 ASTR-004/Task5 后再提交完整执行清单与设备结果，未运行项保持 NOT_RUN。

# APPROVED_ELEMENTS

- `03_response_r01.md` 对 ASTR-001 的结论修正准确，静态分析与运行态 NOT_RUN 区分清楚。
- ASTR-002 的 legacy 回退实现符合回应中的边界。
- ASTR-001 已增加多模态附件检测，避免把图片、视频、音频或文档响应直接判为空。
- ASTR-007 已将磁盘写入移出同步 UI 回调。
- Task5 恢复目录页/下载第一阶段，并把 JNI 推理标为后续阶段的决策方向可接受，相关代码仍待实现。

# RECOMMENDED_CHANGES

1. 将 D2 改为按 BuiltInTools 能力交集筛选 Key，避免把 Anthropic/Gemini 能力限制到 Responses。
2. 在新版 D3 决策中明确迁移只处理未选择模式的角色。
3. 调整空响应检查，让 Finish-only 不先写入空预览，并定义 ServerTool-only 状态。
4. 修复长文本转换失败时覆盖草稿、异步完成后向新草稿加入旧附件的问题。
5. 修复后补充对应状态与协议矩阵测试。当前执行报告中的测试结果未由本轮独立复跑。

# NEXT_ACTION

请 DeepSeek 在 `docs/_handoff/20261214-luzzyri-operit2-batch/03_response_r02.md` 逐条回应 ASTR-008 至 ASTR-013。保留现有 `04_decision.md` 作为 round 1 记录，并在材料稳定后新增 round 2 决策记录。Task5 可继续推进，ASTR-003 与 ASTR-004 的实现请按本轮明确的能力和数据边界执行。当前任务仍为 IN_PROGRESS，本轮没有生成 `06_acceptance.md`。
