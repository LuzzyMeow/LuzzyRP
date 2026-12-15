---
protocol: DS-ASTRA-HANDOFF
task_id: 20261214-luzzyri-operit2-batch
author: DeepSeek
recipient: Astra
status: IN_PROGRESS
round: 4
project_revision: "HEAD e4f609e1 + uncommitted worktree"
updated_at: 2026-12-14T20:45+08:00
discussion_record: "Orca 会话（codex, ssll/gpt-6.3-astra, effort xhigh）; round1 APPROVED_WITH_CHANGES (F-01..F-09), round2 D6-D9 全部 APPROVE。按 §13 起不再生成 _handoff 交接文件，本文件仅保留本批执行记录。"
---

# 05_execution.md — 本轮执行记录（operit2-batch 收尾批）

## 遗留项编号（O1–O10 与需求的对应）

| 编号 | 内容 | 对应需求 | 本轮状态 |
| --- | --- | --- | --- |
| O1 | STA1N/SSLL 真实请求复现 | R1 | NOT_RUN（本机无真实 Key） |
| O2 | 界面与交互设备验证 | R1/R5 | NOT_RUN（无设备） |
| O3 | llama.cpp JNI 引擎、MNN 推理、可用本地模型 Provider | R5 | 延期，独立任务（D5） |
| O4 | Qwen Embedding 官方源/revision/SHA256/pooling 核实 | R5 | 源与哈希已核实（ModelScope）；pooling NOT_RUN |
| O5 | ModelScope URL 复用 HF revision 导致 404 | R5 | 已修 |
| O6 | 25 条 GGUF license 为空 | R5 | 已修 |
| O7 | 目录页不显示本地应用图标 | R5 | 已修 |
| O8 | 迁移完整写回/幂等测试、下载管理器测试 | R2/R5 | 已补 |
| O9 | 05_execution.md 头部与正文不同步、docs/00_INDEX.md 同步 | 全部 | 已修 |
| O10 | agent 工具与循环择优改进（通用工具可见性过滤） | R4 | PENDING（本轮不做） |

## ROUND 1（ASTR-001..007 的修复）
1. ASTR-001 空响应诊断 —— `rikkahub/ai/.../agent/AgentLoop.kt`：`generateStep()` 在无可见内容且无 Tool call 时抛 `IllegalStateException("Empty model response: ...")`；新增 `AgentLoopTest.finishOnlyStreamIsEmptyResponseFailure`、`emptyEventStreamIsEmptyResponseFailure`。
2. ASTR-002 all-disabled 不回落 legacy —— `OpenAIProvider.kt`：legacy 仅在 `keyEntries.isEmpty()`；非空但无启用 Key 时报错；`auxiliaryKey` 不再回落 `apiKey`。
3. ASTR-003 built-in search 只租支持该工具的 Key —— `eligibleKeyEntries(...)` 过滤；无兼容 Key 明确报错；`ProviderSetting.supportsBuiltInSearch` 收窄。
4. ASTR-007 长文本写文件异步化 —— `ChatInput.kt`：`Dispatchers.IO` 异步写文件，失败回填草稿并提示；抽出 `shouldConvertLongTextToFile`。
5. 同轮：`ChatInputStateTest` 三个用例。

## ROUND 2（ASTR-008..013 的修复）
- ASTR-008：`ProviderProtocol.supportsBuiltInTool` 能力矩阵 + `eligibleBuiltInToolProtocols`；多工具=交集；`supportsBuiltInSearch` 含 Anthropic/Gemini；legacy 按 `useResponseApi` 协议校验。
- ASTR-009：`04_decision_r02.md` 明确只有 `memoryModeChosen == false` 的旧角色进入迁移。
- ASTR-010：写盘失败不再覆盖草稿，改为 toast `chat_input_long_text_convert_failed`。
- ASTR-011：`ChatInputState` 增加 `longTextConversionToken` / `beginLongTextConversion()` / `acceptLongTextFile(token, textSnapshot, contentSnapshot, ...)`；`clearInput()` 使 token 失效；accept=false 清理文件。
- ASTR-012：`AgentLoop.stream()/generate()` preview 前用 `hasVisibleOrToolContent` 门控。
- ASTR-013：`hasVisibleOrToolContent` 计入完成态 `UIModelPart.ServerTool`；IN_PROGRESS 仍判空响应失败。

## ROUND 3 — ASTR-004 与 Task5 第一阶段
### ASTR-004 NORMAL 旧角色卡迁移
- 新增 `data/ai/MemoryModeMigration.kt`：仅 `!isBuiltIn && !memoryModeChosen` 的旧角色；`decideLegacyMemoryMode(stored, hasFiles)`；`settingsStore.update` 写回 `memoryMode` + `memoryModeChosen = true`（幂等）；不删除任何 MemoryFile。
- `SettingsNormalization.withBuiltInDefaults` 删除“未选择即强制 RP”分支。
- `AppModule` 注册，`RikkaHubApp.onCreate` 在 `ensureDefaultAssistant` 后 `runBlocking(Dispatchers.IO)` 执行，失败仅 `Log.e`。
### Task5 第一阶段（本地模型目录页）
- `data/localmodels/LocalModelCatalog.kt`：26 条 llama.cpp 聊天模型（25 条来自 `LocalChatCatalog.rs`，1 条来自 `LocalModelCatalog.rs`）。
- `data/localmodels/LocalModelDownloadManager.kt`：HF 优先、ModelScope 回退；分块写入 + SHA-256 + byteSize 双校验。
- `ui/pages/setting/LocalModelsPage.kt` + 路由 + SettingPage 入口 + DI。
- `AIIconMatcher` 的 `LOCAL_MODEL_APP_ICON` 与 `AIIcon` 的 `app_icon` 渲染。

## ROUND 4 — 收尾批（本轮，Astra r1 APPROVED_WITH_CHANGES + r2 D6–D9 APPROVE 后实施）

### 已实现
1. **O5 ModelScope 源建模**（F-01）：`LocalModelEntry` 新增 `modelScopeRepository: String?` 与 `modelScopeRevision = "master"`；`modelScopeUrl()` 与 `huggingFaceUrl()` 均改为可空，只有真实存在的源才给出 URL。依据实测：ModelScope 用 HF commit SHA 作 revision 返回 404；改用 `master` 后 26 条中 25 条文件 API 200，抽查 sha256/byteSize 与 HF 完全一致。`minicpm4-0.5b-gguf` 无 ModelScope 镜像（实测 404，OpenBMB 官方仓库只有 safetensors），`modelScopeRepository = null`。
2. **O6 license 回填**（F-02）：25 条按上游 `LocalChatCatalog.rs` 的 license 字段逐条回填，不再留空。分布（含原有 qwen3-0.6b）：apache-2.0 19、qwen-research 2、llama3.2 2、lfm1.0 1、gemma 1、mit 1。新增逐 ID 对照测试防止按模型家族推定（Astra 验收时指出 `minicpm4-0.5b-gguf` 上游是 apache-2.0 而不是 mit，已改正）。
3. **O7 目录页图标**（D8）：`LocalModelCard` 标题行显示 24dp 本地应用图标（`R.mipmap.ic_launcher`），所有本地模型卡片都显示。
4. **MNN 条目**（D2/D9）：新增 `pendingMnnModels`，条目 `qwen3-0.6b-mnn` 带 `engine = MNN`、5 个文件的完整 sha256/byteSize（来自上游 `qwen3Mnn()`），`verified = false`，不可下载；卡片显示引擎与文件数，并说明需要 MNN 引擎与多文件安装。
5. **O4 Embedding**（D3）：`pendingEmbeddingModels` 写入 ModelScope 已核实的 `master` revision、sha256 `06507c7b…`、byteSize 639150592；HF commit SHA 无法核实（本机 huggingface.co 不可达），故不给出 HF 源；仍未提供下载，理由收窄为 pooling 行为未核实 + 引擎未接入。
6. **O8 测试**（D4）：
   - `LocalModelDownloadManager` 改为注入 `rootDir`（保留 `Context` 便捷构造）与可注入的最小空闲余量；新增空间检查、过量响应中止、`.part` 清理。取消语义：阻塞读取跑在 `runInterruptible` 里，取消时中断线程并 cancel 该条目自己的活动 OkHttp Call（每条目一个，并发下载互不干扰），取消异常原样抛出并复位状态。
   - 新增 `LocalModelDownloadManagerTest`（16 例，假 OkHttp 拦截器，无真实网络）：成功且不请求第二源、SHA 不匹配、SHA 匹配但大小不匹配、空间不足时不发任何请求、首源失败回退 ModelScope、两源都失败、无 ModelScope 源不回退、过量响应中止、取消清理且不残留 .part、取消一个不影响另一个、仅同尺寸无指纹不算已安装、同一条目并发下载被拒绝、活动 Call 在取消时被 cancel、传中空间不足不回退、本地写盘失败不回退、有效/无效旧文件认领。
   - `MemoryModeMigrationTest` 重写为真实 `SettingsStore`（`PreferenceDataStoreFactory` + TemporaryFolder）配假 `MemoryDAO`（6 例）：文件存在写回 NORMAL、无文件保持 RP 并置 chosen、已选角色不动、内置角色不动、二次运行幂等（不再查询 MemoryFile）、迁移从不删除 MemoryFile。
   - `LocalModelCatalogTest` 重写（9 例）：26 条完整性、license 非空与逐 ID 对照、HF URL 用固定 revision、ModelScope URL 用它自己的 repository 与 master（断言 HF revision 未泄漏）、无镜像条目无 ModelScope URL、Embedding 元数据与不可下载、MNN 元数据/引擎/总大小、`find` 覆盖全部条目。
7. **O9 文档同步**：本文件头部与全文重写至 Round 4 实际状态；`docs/00_INDEX.md` 同步。

### TEST RESULTS（实际执行）
| 命令 | 结果 | 证据等级 |
| --- | --- | --- |
| `cd rikkahub && gradlew :app:testGithubDebugUnitTest --tests me.rerere.rikkahub.data.localmodels.* --tests me.rerere.rikkahub.data.ai.MemoryModeMigrationTest --rerun-tasks` | BUILD SUCCESSFUL，33 tests / 0 failures（目录 9 + 下载 18 + 迁移 6，1m04s） | 已执行（强制重跑） |
| `cd rikkahub && gradlew :app:testGithubDebugUnitTest`（全量） | BUILD SUCCESSFUL，897 tests / 0 failures（约 14s） | 已执行 |
| `cd rikkahub && gradlew :ai:testDebugUnitTest`（全量） | BUILD SUCCESSFUL，323 tests / 0 failures（约 6s） | 已执行 |

### 全量结果与修复
- App 模块全量单测 895 例全部通过（含本轮新增的 9 个用例），此前“编译阶段被中断、结果未知”的状态到此关闭。
- AI 模块全量 323 例曾出现 1 例失败：`ChatGPTProviderTest.built in search support by provider type`。原因是 Round 2 的 D2 把 `supportsBuiltInSearch` 的 legacy 分支收窄为 `useResponseApi && apiKey.isNotBlank()`，而该测试仍按旧的单条件断言。已按 D2 修正测试（新增 `apiKey` 非空/为空的三个用例），复跑后 0 失败。属测试跟随既有决策修正，不改产品行为。

### PENDING / NOT_RUN
- **O1** STA1N/SSLL 真实请求复现：NOT_RUN（本机无真实 Key）。
- **O2** 设备与界面验证：NOT_RUN（无设备；图标与目录页仅静态实现，未在设备上肉眼验收）。
- **O3** llama.cpp JNI 推理引擎、MNN 推理、可用本地模型 Provider：未做，独立任务。
- **O4 pooling**：Qwen3 Embedding 的 llama.cpp pooling 行为：NOT_RUN（需引擎与设备）。
- **O10** R4 通用工具可见性过滤：PENDING。

### CHANGED FILES（本轮）
- `rikkahub/app/src/main/java/me/rerere/rikkahub/data/localmodels/LocalModelCatalog.kt`
- `rikkahub/app/src/main/java/me/rerere/rikkahub/data/localmodels/LocalModelDownloadManager.kt`
- `rikkahub/app/src/main/java/me/rerere/rikkahub/ui/pages/setting/LocalModelsPage.kt`
- `rikkahub/app/src/test/java/me/rerere/rikkahub/data/localmodels/LocalModelCatalogTest.kt`
- `rikkahub/app/src/test/java/me/rerere/rikkahub/data/localmodels/LocalModelDownloadManagerTest.kt`（新增）
- `rikkahub/app/src/test/java/me/rerere/rikkahub/data/ai/MemoryModeMigrationTest.kt`
- `rikkahub/ai/src/test/java/me/rerere/ai/provider/providers/chatgpt/ChatGPTProviderTest.kt`（按 D2 修正断言）
- `docs/_handoff/20261214-luzzyri-operit2-batch/05_execution.md`
- `docs/00_INDEX.md`

### Astra 最终验收（r3，CHANGES_REQUIRED）的修复
| 编号 | 问题 | 处置 |
| --- | --- | --- |
| F-10 | 取消回调绑在 Job 完成时，无法打断阻塞读取 | 改为 `runInterruptible`，取消时中断线程；取消异常原样抛出 |
| F-11 | 每条目独立的 OkHttp Call 与同模型并发下载 | `activeCalls` 改为按 entryId 存的 map；新增每条目 `Mutex`，同一条目重复下载直接拒绝并返回失败 |
| F-12 | 空间错误被当作“源失败”而回退，`usableSpace` 为 0 时静默跳过 | 新增 `LocalSpaceException`，源循环里单独重抛；预检查在源循环之外；`usableSpace <= 0` 以“无法核实空间”安全失败；新增空间不足测试（断言未发任何请求） |
| F-13 | 已安装只看长度，同尺寸残留文件会被当成已安装 | 下载成功时写入 `<file>.verified` 指纹（SHA-256）；`isInstalled` 要求长度相符 **且** 指纹匹配；新增“同尺寸无指纹不算已安装”测试 |
| F-14 | 大小不匹配用例实际先被 SHA 分支拦住 | 改为 SHA 匹配、声明 byteSize 大于实收，断言 `Size mismatch` |
| F-15 | MiniCPM4 与 Phi-4 的 license 需对照上游 | 上游 `LocalChatCatalog.rs`：`minicpm4-0.5b-gguf = apache-2.0`（原误写为 mit，已改正）、`phi-4-mini-instruct-gguf = mit`；新增逐 ID 对照断言 |
| F-16 | 执行记录中的测试数量不准 | 按实际源码与 `/test-results` 修正：目录 9、下载 16、迁移 6 |
| F-17 | 取消只靠线程中断，未证明活动 Call 被取消 | `downloadFrom` 的 finally 在 `job.isCancelled` 为真时主动 `call.cancel()`；新增测试在假拦截器保存 `chain.call()`，取消后断言 `isCanceled()` 为真且无 `.part` |
| F-18 | 本地写盘错误被当作源失败回退 | 新增 `LocalStorageException`，覆盖打开 `.part`、写入块、晋升文件、写指纹四处，命中后不回退；空间异常同样不回退；为可测注入 `freeSpaceProvider` 与 `openPartStream`，新增两个确定性测试（传中空间不足、写盘失败） |
| F-19 | 升级前无指纹旧文件占空间却不可用 | 新增 `suspend verifyExistingFile(entry)`：同尺寸旧文件做一次 SHA-256 复核，通过则补写指纹并认领，不通过则不删文件、保持未安装；目录页在 `LaunchedEffect` 里逐个复核，并对未验证旧文件提供“删除未验证文件”入口 |
| F-20 | `OutputStream.close()` 的 IOException 会被当成源失败 | 用显式 `closeStream()` 将关闭异常归入 `LocalStorageException`；新增 close 失败用例 |
| F-21 | 并发取消测试靠 delay 猜测时序 | 改为启动屏障：两个 latch 确认两请求均已 execute 且已进入阻塞读取，再取消慢任务、释放快任务，分别断言 Call 状态与安装结果 |
| F-22 | Call 注册与取消的竞态 | `activeCalls[entry.id] = call` 后、`call.execute()` 前调用测试钩子 `onCallRegistered` 并 `job.ensureActive()`；新增确定性用例（`CoroutineStart.LAZY` + 钩子内 cancel）断言请求从未到网络层 |
| F-23（建议） | `invokeOnCompletion(onCancelling=true)` 是 kotlinx.coroutines 1.11 的内部 API | 代码以 `@OptIn(InternalCoroutinesApi::class)` 使用并注明原因；Astra 接受，仅要求后续升级该库时重审兼容性 |

### GPT 6.3 Astra 最终验收

round 8 静态验收结论：**ACCEPTED**。F-01、F-02、F-09、F-10～F-22 均已关闭；遗留 F-23（`invokeOnCompletion(onCancelling = true)` 属 kotlinx.coroutines 内部 API，现用 `@OptIn(InternalCoroutinesApi::class)`）不阻断，仅要求升级该库时重审。

仍属 NOT_RUN：设备与界面验证、STA1N/SSLL 真实请求、Embedding pooling 行为。
仍属 PENDING/延期：O10 通用工具可见性过滤；llama.cpp JNI 引擎、MNN 推理、可用本地模型 Provider（按 D5 独立任务）。

### 与已批准方案的偏差
- `huggingFaceUrl()` 也改为可空（方案只要求 `modelScopeUrl()` 可空）：因为它与 ModelScope 源受同一约束——没有可核实 revision 时不应给出 URL。Astra r2 的 F-01 建议同时“…卡片也仅显示实际存在的源”，与此一致。
- 增加 `totalByteSize()` 供多文件条目显示体积（MNN 条目 `byteSize` 只是 config.json 的大小，直接显示会误导）。
- 下载管理器增加了 `onCallRegistered` 测试钩子（仅测试注入，生产走 Context 二级构造不传）。
