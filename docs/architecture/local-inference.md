# 本地推理（llama.cpp JNI）架构与现状

## 1. 范围

目标：把 llama.cpp 作为 CPU 推理引擎接进 `rikkahub` 的 `ai` 模块，并接到现有 Provider 层，使本地已安装的 GGUF 聊天与嵌入模型可用。

本轮不包含 GPU 后端、下载断点续传与 APK 体积专项优化。目录只保留 llama.cpp 引擎。

## 2. 上游与构建

- 上游：`ggml-org/llama.cpp`，固定 tag `v1.1.1` → 提交 `1579b02545274244eb159d204218d8dfab37baf0`。
- 源码获取：官方 GitHub 从本机不可达、gitee 镜像需凭据，实际使用匿名可访问的 GitCode 镜像 `https://gitcode.com/gh_mirrors/ll/llama.cpp`；以 Git submodule 固定在 `rikkahub/ai/src/main/cpp/third_party/llama.cpp`，`.gitmodules` 指向该镜像。
- 来源记录：`rikkahub/ai/src/main/cpp/UPSTREAM.md`（官方/镜像 URL、tag 核验、获取命令、许可证、体积）与 `rikkahub/ai/src/main/cpp/SHA256SUMS`（10 个关键文件哈希）。
- 构建：CMake 3.22.1 + NDK（本机 28.x），ABI `arm64-v8a` 与 `x86_64`；`BUILD_SHARED_LIBS=OFF`，关闭 tests/tools/examples/server/OpenSSL/OpenMP/llamafile/其他后端，仅 CPU 后端，静态链进 `libllamacpp_jni.so`；保留 `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`。
- 产物体积（strip 后）：`arm64-v8a` 15,165,392 字节，`x86_64` 15,204,592 字节（按 ABI 分包时每包约 +15MB）。尚未做 LTO/`-O2` 优化。

## 3. 模块与符号

- `rikkahub/ai/src/main/cpp/`：`CMakeLists.txt`、`jni_bootstrap.cpp`（`nativeBuildInfo`、`nativeLlamaVersion`）、`llama_inference.cpp`（`nativeInitBackend`、`nativeLoadModel`、`nativeGenerate`、`nativeCancel`、`nativeFreeModel` 等，流式回调 + 原子取消标志）。
- `rikkahub/ai/src/main/java/me/rerere/ai/local/llamacpp/`：`LlamaCppEngine`、`LlamaCppRequest`、`LlamaCppError`、`LlamaCppBridge`、`JniLlamaCppEngine`、`NativeLlamaCppBridge`（Kotlin↔JNI 边界，契约先于 native 实现，fake 后端可测）。
- `rikkahub/ai/src/main/java/me/rerere/ai/provider/providers/local/`：`LocalModelProvider`（实现 `Provider<ProviderSetting.OpenAI>`：`listModels` 返回已安装模型、`streamText` 走 llama.cpp、取消调 nativeCancel）、`InstalledLocalModelResolver`。
- `rikkahub/ai/.../provider/ProviderSetting.kt`：`ProviderBackend { REMOTE, LOCAL_LLAMA_CPP }`，挂在 `ProviderSetting.OpenAI.backend`（默认 `REMOTE`，旧数据兼容）；`ProviderManager` 按 backend 路由到 `"local"` provider。
- `rikkahub/app/src/main/java/me/rerere/rikkahub/data/localmodels/`：`LocalModelCatalog`（已核实的 llama.cpp 聊天与 Qwen3 Embedding 模型）、`LocalModelDownloadManager`（hf-mirror → HuggingFace → ModelScope 回退、SHA-256 + byteSize 双校验、`.verified` 指纹、空间/取消处理）、`DownloadedLocalModelResolver`（读已安装路径）。
- 目录页：`rikkahub/app/.../ui/pages/setting/LocalModelsPage.kt`。

## 4. 测试与验证

- JVM 单测：`:ai:testDebugUnitTest` 356 例、`:app:testGithubDebugUnitTest` 906 例，均 0 失败。来源回退由 `LocalModelDownloadManagerTest` 覆盖 hf-mirror 首选、HuggingFace 回退、ModelScope 最终回退；目录测试覆盖已核实嵌入条目与无 MNN 条目。
- Instrumentation（`medium_phone(AVD)` API 35）：`:ai:connectedDebugAndroidTest` 7 例 0 失败——3 例 JNI 冒烟 + 3 例聊天 GGUF 端到端 + 1 例 Qwen3 Embedding 端到端。
- 真实模型：`Qwen3-0.6B-Q8_0.gguf`（639,446,688 字节，sha256 `9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031`，来源 ModelScope 官方镜像）。设备端实测：加载约 0.77s，首 token 约 12.2s，总时长约 15s（6 token，结束原因 STOP，生成文本片段「你好」）；首 token 后取消返回 CANCELLED；重复加载释放两次成功。
- 真实嵌入模型：`Qwen3-Embedding-0.6B-Q8_0.gguf`，639,150,592 字节，SHA-256 `06507c7b42688469c4e7298b0a1e16deff06caf291cf0a5b278c308249c3e439`。ModelScope revision 为 `master`，HF/hf-mirror 使用 `main`。设备端读取 `llama_pooling_type(ctx)` 得到 `LLAMA_POOLING_TYPE_LAST (3)`，输出维度 1024，向量非零，L2 范数 `1.0000000033`，相同中文文本余弦相似度 `1.0`，单次加载与推理约 4.156s，两次总计约 7.440s。
- 已知环境陷阱：`:ai:connectedDebugAndroidTest` 结束会卸载测试包并清掉其外部文件目录，端到端验证需把模型放在 `/data/local/tmp/` 并用 instrumentation 参数 `modelPath` 指定，或测试前重新推送。

## 5. 未完成 / 后续

- 其他模型格式与 GPU 后端。
- APK 体积优化（release 的 `-O2`/LTO/`gc-sections`，发行只保 `arm64-v8a`）。
- STA1N/SSLL 真实请求复现（缺真实 Key，NOT_RUN）；R4 通用工具可见性过滤（PENDING）。
- 真机验证（目前只在模拟器上跑通）。
