# 本地模型页设计（对标 Operit2）与模型目录

> 目标（用户需求）：实现 operit2 的本地模型列表页并功能全面对标；额外补充 Qwen 本地嵌入模型 0.6B；补充魔塔（ModelScope）官方源；本地模型供应商图标显示应用图标。

## 一、Operit2 的实现方式（事实）
- 引擎：llama.cpp（GGUF）与 MNN；STT/TTS 用 sherpa-onnx。Android 侧 `AndroidLocalInference.kt`，iOS 侧 `AppleLocalInferenceBridge.mm` / `AppleLocalInferenceRunner.swift`。
- 清单：`core/crates/provider/local-model/src/LocalModelCatalog.rs` 的 `LocalModelManifest`（id/version/engine/license/源码 repository+revision、files[relativePath,sha256,byteSize]）。
- 下载：每个模型声明 HuggingFace 源与 ModelScope 官方源，按 revision 固定 URL 拉取并按 sha256 校验。
- 目录服务：`LocalModelService`、`ModelCatalogService`；Flutter UI：`LocalModelSettingsPanel.dart` / `LocalModelFileImportDialog.dart`。

## 二、官方源 URL 规则
- HuggingFace：`https://huggingface.co/{repository}/resolve/{revision}/{file}`
- ModelScope（魔塔官方）：`https://modelscope.cn/models/{repository}/resolve/{revision}/{file}`
- 国内优先 ModelScope，失败回退 hf-mirror（`https://hf-mirror.com/{repository}/resolve/{revision}/{file}`）。

## 三、LuzzyRi 现状与缺口
- RikkaHub/LuzzyRi 目前无本地推理引擎（无 llama.cpp/MNN/onnx 运行时），也没有本地模型 Provider。
- 因此“全面对标”的**推理内核**属于大型独立工作项：需要引入 native 推理（llama.cpp JNI 或 MNN），并处理 ABI、模型加载、tokenizer、流式输出、内存。**本轮未实现，标记 NOT_RUN。**
- 可先落地且低风险的部分：本地模型**目录数据 + 列表页 + 下载管理 + 图标回退 + 供应商分类**；推理引擎接入列为后续阶段。

## 四、模型目录（operit2 现有聊天模型 + Qwen 嵌入 0.6B 新增）
| id | 显示名 | 引擎 | HF repository | ModelScope repository | 备注 |
| --- | --- | --- | --- | --- | --- |
| qwen3-0.6b-gguf | Qwen3 0.6B (llama.cpp) | llama.cpp | Qwen/Qwen3-0.6B-GGUF | Qwen/Qwen3-0.6B-GGUF | 文件 Qwen3-0.6B-Q8_0.gguf，约 639MB |
| qwen3-0.6b-mnn | Qwen3 0.6B (MNN) | MNN | taobao-mnn/Qwen3-0.6B-MNN | taobao-mnn/Qwen3-0.6B-MNN | 多文件（config/llm.mnn/权重/tokenizer） |
| qwen3.8-27b-gguf | Qwen3.8 27B | llama.cpp | (见 manifest) | (见 manifest) | 大模型 |
| qwen3.5-0.8b-gguf | Qwen3.5 0.8B | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| qwen2.5-coder-0.5b-instruct-gguf | Qwen2.5 Coder 0.5B | llama.cpp | (见 manifest) | (见 manifest) | 代码 |
| spark-x2.6-1.7b-gguf | Spark X2.6 1.7B | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| spark-x2.6-4b-gguf | Spark X2.6 4B | llama.cpp | (见 manifest) | (见 manifest) | 中等 |
| smollm2-135m-instruct-gguf | SmolLM2 135M | llama.cpp | (见 manifest) | (见 manifest) | 极小 |
| minicpm4-0.5b-gguf | MiniCPM4 0.5B | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| llama-3.2-1b-instruct-gguf | Llama 3.2 1B | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| gemma-3-1b-it-gguf | Gemma 3 1B | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| lfm2.5-1.2b-instruct-gguf | LFM2.5 1.2B | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| phi-4-mini-instruct-gguf | Phi-4 Mini | llama.cpp | (见 manifest) | (见 manifest) | 小模型 |
| **qwen3-embedding-0.6b-gguf** | **Qwen3 Embedding 0.6B** | **llama.cpp (embedding)** | **Qwen/Qwen3-Embedding-0.6B-GGUF** | **Qwen/Qwen3-Embedding-0.6B-GGUF** | **新增：本地向量/嵌入，供普通记忆 recall** |

> 注：表中“(见 manifest)”为 operit2 `LocalModelCatalog.rs` 内固定 repository/revision，落地时从参考仓库对应 manifest 精确抄录并校验 sha256；本轮不臆造未核实数值。

## 五、供应商图标 = 应用图标
- RikkaHub `AIIconMatcher.computeAIIconByName` 按名称返回 `assets/icons/*`；本地模型供应商命名（如“本地模型”“Local”）应命中一个 local 规则，返回应用图标资源（从 launcher 图标复制为 `assets/icons/luzziri.png` 或在 `ProviderLogo` 对 local 分类直接渲染 `R.mipmap.ic_launcher`）。
- 供应商目录新增 `category=local` 标记，`ProviderLogo` 对 local 优先使用应用图标。

## 六、分阶段实施计划
- 阶段 A（低风险，建议先做）：新增 `LocalModelCatalog`（上表数据对象）+ 设置页“本地模型”列表（显示/大小/来源）+ 下载到 `filesDir/local_models/`（OkHttp，进度、sha256 校验、删除）+ ModelScope 优先源 + local 图标回退。**本轮未实现（NOT_RUN），已完成目录与设计。**
- 阶段 B：接入 llama.cpp JNI（GGUF）承载聊天与 embedding；注册 `LocalModelProvider`，模型 type=CHAT/EMBEDDING，接入记忆 recall 的 embedding 选择。
- 阶段 C：MNN（可选）、模型连接自检、量化档位、后台下载与断点续传。

## 七、本轮状态
- 已完成：源码调研、目录梳理、官方源规则、图标策略、分阶段计划（本文）。
- 未完成（NOT_RUN）：本地模型列表页 UI、下载实现、推理引擎、Provider 接入。
- 原因：本地推理引擎移植属于大型原生工程，单轮无法安全完成；为避免伪造“可用”结论，明确标注未实现。