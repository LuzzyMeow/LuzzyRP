# Operit2 横向对比与择优建议

> 依据：Operit2 main@46f252e3 源码阅读（Rust Core + Flutter + 原生本地推理）与 LuzzyRi（基于 RikkaHub）现状静态对照。

## 一、总体架构差异
- Operit2：Flutter UI + Rust Core（`core/crates`）+ Android/iOS 原生推理桥；能力以“ToolPkg 插件”扩展（plan_mode、goal_mode、subagents 都是插件）。
- LuzzyRi：纯 Kotlin/Compose + Koin + Kotlin AgentLoop；内置 todo/goal/plan 工具（PTC 式，存 app 私有 `agent-work/`），工具走受限 Tool 管线，无任意代码执行。
- 结论：LuzzyRi 架构更轻、可维护；Operit2 的插件化与本地推理不适合整体照搬，应“择优借鉴”。

## 二、内置计划/目标/待办工具对比
| 能力 | Operit2（plan_mode/goal_mode 插件） | LuzzyRi（AgentWorkTools.kt） | 结论 |
| --- | --- | --- | --- |
| 待办 CRUD | 有 | `todo_list/add/update/delete` | 已对齐 |
| 目标读写/状态 | 有（goal 面板 + 持久化） | `goal_get/set/status` | 已对齐 |
| 有序计划 | 有（plan 文件、ask、handoff、XML 渲染、工具过滤） | `plan_get/set/step_update` | 基础已对齐；高级能力可后续 |
| 计划文件/handoff | 有 | 无 | 可后续（P2） |
| 子代理 | 有（subagents 插件） | 无（无 DSH Node/任意代码） | 不在本项目范围（安全约束） |

LuzzyRi 的 `AgentWorkTools.kt` 已覆盖 operit2 计划/目标工具的核心语义（含 `plan_step_update` 状态机、`goal_status` active/paused/completed），无需重写。

## 三、供应商与模型目录对比
- Operit2：`ModelCatalog.rs` 维护稳定供应商 ID/分类（subscription/plugin/vendor/relay/local/custom）、多语言名、logo 资源；`models.dev` 目录带内置快照 + 后台更新 + 规范化识别（上下文/能力/思考档位/价格）。
- LuzzyRi：`ProviderSetting` 密封类 + `DEFAULT_PROVIDERS`/`LEGACY_DEFAULT_PROVIDERS`、`AIIconMatcher` 按名称匹配图标；模型能力从 models.dev（`assets/models_dev.json`）识别。
- 可借鉴点：
  - P1 供应商分类与本地/插件/中转的显式标记（利于“本地模型供应商图标=应用图标”的落地）。
  - P2 模型目录规范化匹配的兜底（LuzzyRi 已有 models_dev 资产，可增强 canonical 匹配）。
  - 本地模型目录/下载/引擎（见 `LOCAL_MODELS.md`，引擎为本轮未实现项）。

## 四、Agent loop 对比
- Operit2：Rust 运行时 + 工具包 + 子代理编排；支持流式、工具过滤（plan_mode_tool_filter）、计划交接（handoff）。
- LuzzyRi：`ai/.../agent/AgentLoop.kt` 单文件循环：流式合并、工具审批、暂停/续行、逐步 usage 统计；本轮未改动。
- 结论：核心循环健壮；不建议引入子代理/任意代码执行。可借鉴“工具可见性过滤”（按模式裁剪工具集），作为 P2 优化。

## 五、本轮“择优”落地
- 已确认 LuzzyRi 现有内置工具已对齐 operit2 计划/目标核心，不引入破坏性改动。
- 具体可落地优化（建议后续，按优先级）：
  - P1：`supportsBuiltInSearch` 由“供应商级”改为“按当前所选 key 协议判定”，避免混用协议时给 Chat Completions 附加 web_search 造成 400（见静态分析报告）。
  - P2：为本地模型供应商增加分类与图标（应用图标）回退。
  - P2：模型目录规范化匹配增强。
- 本轮未做高风险重构；遵循“不改变核心行为、不引入回归”原则。

## 六、operit2 本地聊天模型清单（供 Task 5 参考）
`qwen3-0.6b-gguf`、`qwen3-0.6b-mnn`、`qwen3.8-27b-gguf`、`qwen3.5-0.8b-gguf`、`qwen2.5-coder-0.5b-instruct-gguf`、`spark-x2.6-1.7b-gguf`、`spark-x2.6-4b-gguf`、`smollm2-135m-instruct-gguf`、`minicpm4-0.5b-gguf`、`llama-3.2-1b-instruct-gguf`、`gemma-3-1b-it-gguf`、`lfm2.5-1.2b-instruct-gguf`、`phi-4-mini-instruct-gguf`。