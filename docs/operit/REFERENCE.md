# Operit2 参考仓库（只读）

- 上游：https://github.com/AAswordman/Operit2
- 参考提交：`46f252e31b8c2d87fac8e982fb5a80e0c27403be`（main，拉取于 2026-12-14）
- 本地路径：`docs/Operit2/`（**稀疏源码检出**，深度 1、`--filter=blob:none`，仅检出源码/文档/插件目录；因上游仓库约 986MB，未做全量克隆。已在 `.gitignore` 忽略，不提交主仓库）
- 形态：Flutter 前端（apps/flutter）+ Rust Core（core/crates）+ Android/iOS 原生本地推理桥。

## 关键目录
- `core/crates/provider/local-model/`：本地模型清单、下载、引擎与 Provider（llama.cpp / MNN / sherpa-onnx）
- `core/crates/foundation/model/`：供应商目录与模型识别（ModelCatalog / ModelsDevCatalog）
- `core/crates/runtime/application/src/services/`：LocalModelService / ModelCatalogService
- `apps/flutter/app/lib/ui/features/settings/local_models/`：本地模型设置 UI
- `apps/flutter/app/android/app/src/main/kotlin/app/operit/AndroidLocalInference.kt`：Android 本地推理桥
- `plugins/packages/buildin/plan_mode`、`goal_mode`：计划/目标 ToolPkg 插件
- `plugins/packages/external/subagents`：子代理插件
- `docs/model-catalog.md`：模型目录与识别规则

## 复用约定
- 仅作只读参考；不要在 `docs/Operit2/` 内开发。
- 需要时按提交 `46f252e3` 重新拉取。
- 对比分析与落地设计见 `docs/operit/` 下 `COMPARISON.md` 与 `LOCAL_MODELS.md`。