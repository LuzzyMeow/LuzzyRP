# AGENTS.md

## 仓库位置与版本

仓库只维护单 `main` 分支。本文件管辖 `rikkahub/` 子树；RP-Hub 子工程位于仓库根目录，两个子工程都只发布 debug APK，不执行 `assembleRelease`、`bundlePlayRelease` 或任何 release/AAB 发布。

| 目录 | 项目形态 | 应用名 | applicationId | versionName / versionCode |
| --- | --- | --- | --- | --- |
| `/` | RP-Hub WebView 壳 | `LuzzyRP` | `com.luzzymeow.luzzyrp` | `2.0.6.8` / `31`（已装机） |
| `/rikkahub/` | 基于 RikkaHub `c08d720` 的 LuzzyRi 二创版 | `LuzzyRi` | `com.luzzymeow.luzzyrp.rikkahub` | `1.0.47` / `48`（已装机） |

当前 LuzzyRi 以 `1.0.47 / 48` 为构建目标；上一版基线为 `1.0.46 / 47`。`1.0.41` 把记忆整理改为每轮结束立即触发，并修复单轮总结失败中断整批、水位回退，以及新会话在记忆页永远显示 0 条的问题；`1.0.42` 让增强模式自动整理顺带补齐“总结齐全但缺向量”的历史记忆；`1.0.43` 让这类历史会话即使没有新轮次也能被自动发现；`1.0.44` 增加打开会话即补整理与发送后跟随到底部；`1.0.45`–`1.0.47` 完成正则高亮：合并进现有界面偏好页、改为预置色板、去掉自动换色，默认橙色。

版本线规则：LuzzyRi 从 `1.0.0` 开始独立递增，不跟随 RikkaHub 上游版本。LuzzyRP 的 versionName 前三位跟随 RP-Hub 上游 `2.0.6`，只有第四位是自有发布序号（最近内部构建 `2.0.6.7`，当前发布 `2.0.6.8`）。

## documents 索引

- `documents/rikkahub/`：`https://github.com/rikkahub/rikkahub` 在 `c08d720036857445038249220a9168009e3160a0` 的完整上游克隆，作为只读参考与后续 diff 基线。该目录被 `.gitignore` 忽略，不提交。需要恢复时执行：

      git clone https://github.com/rikkahub/rikkahub.git documents/rikkahub
      git -C documents/rikkahub checkout c08d720036857445038249220a9168009e3160a0

- `documents/Milian.png`：酒馆 v3 角色卡回归样本，包含 `ccv3`、角色头像、描述、初始消息，以及一本含两项条目的世界书；用于 `MilianCardImportTest`。
- `documents/README.md`：上述资料的说明与恢复命令。

## 项目定位

`rikkahub/` 是 LuzzyRi 子工程，基于 RikkaHub `c08d720`（上游声明的 3.3.1 工程）构建。业务主体仍是原生 Android Jetpack Compose 应用，LuzzyRP 只做最小必要定制。

- applicationId：`com.luzzymeow.luzzyrp.rikkahub`；debug 后缀为 `.debug`
- versionCode / versionName：`48` / `1.0.47`
- compileSdk：37.2；minSdk：26；targetSdk：37
- JDK 21，Gradle 9.6.0，AGP 9.4.0，Kotlin 2.4.21
- 上游规范仍参考 `documents/rikkahub/AGENTS.md`；本文件只记录 LuzzyRP 的差异与构建要求

## 目录结构

- `app/`：主应用、Compose UI、角色卡/世界书、设置与提示词注入。
- `search/`：搜索服务商 SDK；LuzzyRP 的 Anysearch 位于 `search/src/main/java/me/rerere/search/AnysearchSearchService.kt`。
- `ai/`、`common/`、`document/`、`web/`、`workspace/`、`terminal/`、`ui/` 等：上游模块。
- `web-ui/`：Web 端 UI 源码；Gradle `:web:buildWebUi` 会在构建时执行 `pnpm run build`。
- `documents/`：上游参考与角色卡测试资料，不参与 APK 构建。
- `app/google-services.json`：非机密的本地 Firebase 占位配置，仅用于让 Firebase 插件完成构建；manifest 已关闭 analytics/crashlytics 收集。

## 构建环境

- JDK 21：`D:\.Luzzy\Tool\Java\jdk-21`
- Android SDK：`D:\.Luzzy\Tool\Android\Sdk`
  - platforms：`android-37.0`、`android-37.2`
  - build-tools：`36.0.0`、`37.0.0`
  - NDK：`28.2.13676358`（AGP 构建时安装）
  - CMake：`3.22.1`
- Gradle 用户目录：`D:\.Luzzy\Tool\Gradle`
- `local.properties` 需要包含 `sdk.dir=D:/.Luzzy/Tool/Android/Sdk`，不要提交。

首次构建前，如 `rikkahub/web-ui/node_modules` 不存在：

    cd D:\.Luzzy\LuzzyRP\rikkahub\web-ui
    pnpm install --frozen-lockfile

构建：

    cd D:\.Luzzy\LuzzyRP\rikkahub
    $env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
    $env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
    .\gradlew.bat :app:assembleGithubDebug --no-daemon

产物：

    app/build/outputs/apk/github/debug/app-github-universal-debug.apk

构建成功后只在 `app/build/outputs/apk/github/debug/` 保留产物。**只有用户明确确认这是最终交付版本后，才可以把 APK 副本放到桌面**；未经确认的测试包不要放桌面，也不要主动安装到手机。确认最终版后再复制为：

    C:\Users\Administrator\Desktop\LuzzyRi-<versionName>-debug.apk

RP-Hub 子工程对应桌面产物为 `C:\Users\Administrator\Desktop\LuzzyRP-<versionName>-debug.apk`。安装包文件名前缀必须与手机桌面显示的应用名一致，版本号只作为后缀。

## 构建规则

- 只构建 `assembleGithubDebug`；不要执行 `assembleRelease`、`bundlePlayRelease` 或上架 AAB。
- LuzzyRi 的 versionName 始终使用独立的 `1.0.x` 版本线，从 `1.0.0` 起递增；不要改成 RikkaHub 上游版本号，也不要与 LuzzyRP 的 `2.0.x.y` 混用。
- **每次重新构建并交付 APK 时，必须同时递增 versionCode 与 versionName 的最后一段小版本号**（例如 `1.0.1` → `1.0.2` / `2` → `3`），并同步更新桌面文件名、本文件的版本表和验证清单。
- **未经用户确认的版本不要把 APK 副本放到桌面**；桌面只放用户确认后的最终交付包，其余版本留在构建输出目录或临时目录。
- 调试构建同样不得出现“开发模式”“Debug Mode”、`DebugPage`、隐藏入口或测试专用页面；交付给用户测试的包必须是最终成品形态。
- debug APK 的 applicationId 为 `com.luzzymeow.luzzyrp.rikkahub.debug`。
- 不提交 `build/`、`.gradle/`、`.kotlin/`、`local.properties`、`web-ui/node_modules/`、`web-ui/build/`、`web/src/main/resources/static/` 等构建产物。
- `app/google-services.json` 是占位配置，不是真实 Firebase 凭据；不要替换成用户真实密钥并提交。
- `documents/rikkahub/` 是只读上游克隆，不要在其中提交改动。

## 设备验证

- 只使用用户明确授权的手机 ADB；当前授权设备为小米 `25098PN5AC`（序列号 `df97f3c4`）。执行前先用 `adb devices -l` 确认目标设备状态为 `device`。
- 禁止对 Pico/VR 设备执行任何 ADB 命令（安装、卸载、截图、输入、日志、shell 等），包括当前在线的 `PA921BMGL3190210G`。即使 VR 设备显示为 `device`，也不要使用。
- 没有已授权手机连接时，设备验证一律标记 `NOT_RUN`；不得改用 VR 设备替代，也不得把“编译通过”写成“设备已验证”。
- 覆盖安装使用 `adb install -r`，默认保留应用数据；安装前如需动数据，先确认已有备份。

## LuzzyRP 定制点

以下文件是相对上游的最小改动；拉取上游后优先检查这些文件的冲突。

### 1. 对话内 div/html 面板

- `app/src/main/java/me/rerere/rikkahub/ui/components/richtext/RichMessageContent.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/components/message/ChatMessage.kt`

`RichMessageContent` 把助手/用户文本切成 Markdown 与完整 HTML 容器（`div`、`section`、`article`、`details`、`table` 等），HTML 由独立 WebView 渲染并自适应高度。WebView 关闭网络加载、禁用文件/内容访问，并清洗 `script`、`iframe`、内联事件和 `javascript:` URL；JavaScript 只用于测量高度。不要把这个 WebView 改成可执行任意脚本的通用浏览器。

HTML 面板必须同时设置 `useWideViewPort = true`、`loadWithOverviewMode = false` 和 `WebView.setInitialScale(100)`。高度测量在 JS 中用 `getBoundingClientRect().height * devicePixelRatio` 得到物理像素，Compose 再除以 `LocalDensity.density`；不要直接把 CSS 像素当 dp，也不要在缩放后重复乘除 density，否则面板会只剩表头或被撑成大片空白。`wrapHtml` 中 `html, body` 使用 `overflow: visible; height: auto`，并按 body、`offsetHeight`、`scrollHeight` 取最大值。

### 2. Anysearch 搜索服务商

- `search/src/main/java/me/rerere/search/AnysearchSearchService.kt`
- `search/src/main/java/me/rerere/search/SearchService.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingSearchDetailPage.kt`
- `app/src/main/assets/icons/anysearch.svg`

Anysearch 是默认搜索服务商：`SearchServiceOptions.DEFAULT = AnysearchOptions()`，并置于 `TYPES` / `FACTORIES` 第一位。匿名访问不发送 `Authorization`；填写 API Key 时发送 `Bearer`。支持 `/v1/search` 与 `/v1/extract`。

### 3. 酒馆角色卡导入与世界书

- `app/src/main/java/me/rerere/rikkahub/utils/PngCharacterCardReader.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantImporter.kt`

PNG 导入必须同时支持 `chara`（Base64 v2）与 `ccv3`（原始 v3 JSON）；`character_book.entries` 会映射为一个 `Lorebook`，以 `enabled = true` 创建并绑定到当前导入角色卡的 `lorebookIds`。只绑定当前卡的世界书，不要把其他角色卡或其他世界书自动绑定到它。导入卡片的头像使用卡片 PNG 本身。

卡片 `data.assets` 中的 `x-risu-asset` 与 PNG 文本块 `chara-ext-asset_:N` 一一对应。导入时只保存文本里实际被 `<img="名称">` 引用的资源，按名称写入 `Assistant.imageAssets`，首条消息会拆成 `UIMessagePart.Image` + `UIMessagePart.Text`，不要直接保留占位符。旧卡没有资源映射时，`CharacterCardImageAssets` 会从 `assistant.background` 或角色头像的 PNG 中只读取卡片的 JSON 索引（`ccv3` / `chara`），再按消息实际请求的表达式名惰性解出对应的 `chara-ext-asset_:N` WebP，写入应用 `files/card-image-assets`；不要一次解码全部 232 个资源。消息正文与译文都使用同一个 `splitCardImageParts` 转成 `UIMessagePart.Image`，没有匹配资源时才回退到角色卡图片。

新建或导入角色统一经过 `Assistant.withRpCardDefaults(clearUserFeatures = true)`，默认开启 `enableWebSearch`、加入 `RpGrep` / `RpRandom` 与全部 Luzzy/RP-Hub 预设；`clearUserFeatures = false` 用于已有角色重复同步，必须保留用户手动关闭的联网搜索开关，不能每次同步重新打开。

### 4. 预设体系（RP-Hub + Luzzy）

- `app/src/main/java/me/rerere/rikkahub/data/model/LuzzyRpPresets.kt`
- `app/src/main/java/me/rerere/rikkahub/data/model/LuzzyExtraPresets.kt`
- `app/src/main/java/me/rerere/rikkahub/data/datastore/SettingsNormalization.kt`

预设内容由脚本从仓库根目录 RP-Hub 子工程的 `app/src/main/assets/rphub/assets/js/built-in-content.js` 直接以 Base64 迁移，**禁止手工修改、删减或重新排版内容**。`LuzzyRpPresets.kt` 是生成物；需要更新时重新从根目录 RP-Hub 源生成，而不是在 Kotlin 里改文本。

结构：`破限` 与 4 条 `破限预注入` 保持独立；其余条目合并为单条 `RP-hub预设`；第二/第三人称为互斥预设，共 8 条。`COT` 已删除，`Learning Mode` / `学习模式` / `思维链` 在归一化时按旧 ID 或名称过滤；第二/第三人称仍保留在数据中，但从预设页与助手工具页列表隐藏，只能通过侧边栏用户设置弹窗切换叙事视角。

`LuzzyExtraPresets` 新增 `Luzzy` 预设（id `10000000-0000-4000-8000-000000000020`，priority 895，`AFTER_SYSTEM_PROMPT`），内容为独立提炼的 GM、世界、人物、文风、反套话与回复规则，不是 RP-hub 原文复制；与 RP-hub 冲突时以 RP-hub 的输出格式、时间戳和反抢话规则为准。归一化会补回缺失的 Luzzy 预设；已有助手通过 `Assistant.luzzyPresetVersion` 一次性绑定（版本 1）。

### 5. 用户设置弹窗

- `app/src/main/java/me/rerere/rikkahub/ui/pages/chat/UserSettingsDialog.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatDrawer.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/transformers/UserProfileTransformer.kt`
- `app/src/main/java/me/rerere/rikkahub/data/datastore/Settings.kt`

侧边栏点击头像/昵称打开统一用户设置弹窗；字段包括角色名、叙事视角、偏好设定、详细设定和头像。首次进入聊天且用户名为空时，`ChatPage` 自动弹出一次首次设置引导，用户仍可稍后从侧边栏修改。`UserProfileTransformer` 将姓名、叙事视角、偏好设定和详细设定放入 `<user_profile>` 注入系统提示词；即使只设置视角也会发送，测试见 `UserProfileTransformerTest`。

### 6. RP-Hub 记忆系统

- `app/src/main/java/me/rerere/rikkahub/data/ai/RpMemoryManager.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/RpMemoryConsolidator.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/RpMemoryPrompts.kt`
- `app/src/main/java/me/rerere/rikkahub/data/ai/ChatRequestFactory.kt`
- `app/src/main/java/me/rerere/rikkahub/data/model/RpMemory.kt`
- `app/src/main/java/me/rerere/rikkahub/data/repository/RpMemoryRepository.kt`
- `app/src/main/java/me/rerere/rikkahub/data/db/entity/RpMemoryEntity.kt`
- `app/src/main/java/me/rerere/rikkahub/data/datastore/PreferencesStore.kt`
- `app/src/main/java/me/rerere/rikkahub/data/datastore/SettingsFields.kt`
- `app/src/main/java/me/rerere/rikkahub/service/ChatService.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/setting/MemorySettingsPage.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/setting/MemorySettingsVM.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/components/richtext/MemoryCitation.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/components/message/MemoryCitationDialog.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/components/message/tools/MemoryEmbeddingToolUI.kt`
- `app/src/test/java/me/rerere/rikkahub/data/model/RpMemoryTest.kt`

聊天记忆已从上游 Markdown 记忆文件/工具切换为 RP-Hub 的逐轮总结与增强向量模式。旧 `MemoryTools` 不再加入工具集，旧记忆提示词不再进入聊天请求；`MemoryFilePage` 等旧数据页面没有主要入口，不要重新接回聊天链路。

默认 `Settings.rpMemory` 为启用、增强模式、保留最近 20 楼、补录并发 5；它在 DataStore 中的 key 为 `rp_memory`，必须保留在 `SETTINGS_FIELDS` 中，否则重启后会丢设置。总结模型沿用 `memoryModelId`（未设置时回退主聊天模型 `chatModelId`，不再回退 `fastModelId`）；增强模式需要 provider 中声明为 `ModelType.EMBEDDING` 的 OpenAI 兼容向量模型，未选择时归一化会选第一个可用向量模型。

运行流程：

- 与 RP-Hub 一致，每轮助手回复结束就立即整理：`MemoryConsolidationScheduler` 的 `maxPendingTurns` 默认 1，空闲计时只作为兜底。不要再改回“攒 6 轮 / 等 2 分钟”，否则聊天过程中一直看不到记忆和“记忆嵌入”卡片，重启后才突然补出来。
- 单轮总结失败不能中断整批：`RpMemoryManager.summarizeConversation` 返回 `RpMemorySummaryResult`，逐轮 `runCatching` 收集 `failedTurns`，再继续生成向量和二次压缩。任何轮次失败或向量失败时，`RpMemoryConsolidator` 不推进水位并把错误写进 `MemoryConsolidationRun.error`，调度器据此停止自动重试，等下一轮对话结束再连同新内容重试。
- 水位只能用“已完成轮次”的 user 时间推进（`rpMemoryTurns().filter { it.isFinished }` 的最大值）。整理要跑几十秒，期间用户可能已经发出下一条还没回复的消息；用 `currentMessages.lastOrNull()` 会把这一轮直接跳过，之后永远不再总结。水位也不允许回退。
- `ensureEmbeddings` 需要补的条目判定要包含“`embeddingQ` 非空但 `dequantizeEmbedding` 解不出向量”的坏数据；补录扫描同样把“总结齐全但缺向量”的会话算进工作量，否则历史空洞永远修不掉。
- 已完成轮次用总结模型生成第三人称记忆，目标轮带前 3 轮作为背景，只总结明确标记的目标轮。
- 超过 `summaryKeepFloors` 的旧 assistant 回复替换为 `[M编号] + 总结`，聊天正文不改动。
- 第 25 轮以前每 5 轮做一次二次压缩，二次总结仍保留源逐轮总结。
- 增强模式用“用户原输入 + 本轮总结”生成 embedding，Int8 最大绝对值量化后以 Base64 存入 `rp_memory_entries`。
- 最新用户输入作为查询，按余弦相似度过滤 0.48、最多召回 10 条，以 `<enhanced_memory_recall>` 附到最新用户消息。
- 编辑、删除或重新生成某条消息时，`ChatService` 从该消息所在楼层起清理记忆，避免旧分支总结替换新回复；没有 source ID 的旧记忆才允许按楼层回退匹配。
- `ChatService.initializeConversation` 在打开会话时调用 `MemoryConsolidationScheduler.onConversationOpened`：待整理轮次立即补做，不必等下一轮结束或重启应用。整理失败一次、进程被杀后“重启才出现记忆”的观感由此消除；仍失败的轮次会保留待整理状态，下次打开会话重试。
- 新会话没有记忆时，`recallWithTrace` 因候选为空返回 null，因此不生成“记忆嵌入”卡片，这是正常行为；第一轮整理完成、写入向量后，下一轮开始才会出现召回节点。判断“记忆没生效”要看 `rp_memory_entries` 是否有记录、`memory_consolidation` 水位是否推进，而不是看首轮有没有嵌入卡片。
- 发送给模型的历史正文会先去除正文引用标记 `[M#]`，再生成/附上 `[M编号]` 总结前缀；不要反过来先压缩再清理，否则模型会丢失总结编号。
- 增强召回会生成仅供界面展示的 `rp_memory_embedding` 工具节点，标题固定“记忆嵌入”，不显示“使用工具”；点击后展示查询、向量模型、候选数、耗时、召回摘要、相似度和来源原句。该节点会持久化在助手消息里，但 `ChatRequestFactory` 请求前必须过滤掉，不能发给模型。
- `[M12]` / `［M12］` 在 Markdown 和 HTML 面板中都被渲染为可点击角标；点击后按 `memoryNo` 从当前会话记忆库读取轮次、总结和来源。普通逐轮记忆优先使用保存的原文；二次压缩记忆会递归展开 `sourceMemoryIds`，按来源消息 ID 展示每一轮的原文。只有旧数据没有来源 ID 或消息已被裁剪时才回退到 `sourceUserText` / `sourceAssistantText`。这是纯渲染层升级，旧导入消息无需重新导入。找不到对应记忆时显示缺失说明。

数据库版本为 35，新增 `rp_memory_entries`（外键关联会话、按 `conversation_id` / `assistant_id` 建索引），`AutoMigration(34, 35)` 已生成 schema。记忆设置页路由为 `Screen.MemorySettings`，可从设置页、侧边栏整理提示和角色详情进入；页面支持模式、总结模型、向量模型、保留楼层、并发、全量补录、停止、统计、时间线、单条重试/删除和清空。模式选择使用下拉框；总结模型未显式设置时显示并跟随 `chatModelId`，仍可手动更换。`ModelField` 不再显示清除叉号；选择自定义总结模型后，卡片下方提供“跟随主聊天模型”按钮用于恢复默认。统计区新增“记忆压缩”卡片：按逐轮 `sourceUserText + sourceAssistantText` 与 `sourceUserText + summary` 统计原始字数、压缩字数、约 token、压缩百分比与节省字数；时间线条目也显示单条压缩字数。该卡片只是统计展示，逐轮总结与二次压缩算法仍按 RP-Hub 原逻辑执行。

会话下拉必须包含“当前角色最近 20 个会话”而不只是“已经有记忆的会话”，否则新建会话永远显示 0 条、也无法在记忆页选中它。选项后缀同时显示 `memoryCount` 和“N 轮待整理”（已完成轮次减去逐轮总结条数），用来解释“已经聊过但暂时还没有记忆”的中间状态。

### 7. 配置迁移与跨应用直读

- `app/src/main/java/me/rerere/rikkahub/data/sync/importer/RikkaHubMigration.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingMigrationPage.kt`
- `app/src/main/java/me/rerere/rikkahub/ui/pages/setting/SettingAboutPage.kt`
- `app/src/test/java/me/rerere/rikkahub/data/sync/importer/RikkaHubMigrationTest.kt`

- `app/src/main/java/me/rerere/rikkahub/data/sync/importer/LocalImportScanner.kt`：扫描外部存储、RikkaHub 外部目录和 LuzzyRP 的交接文件；并探测 `content://com.luzzymeow.luzzyrp[.debug].migration/snapshot`。
- `app/src/main/java/me/rerere/rikkahub/data/sync/importer/RpHubSnapshotReader.kt`：解析 RP-Hub 快照（角色、世界书、分支聊天、逐轮记忆、供应商、记忆设置）。
- `app/src/main/java/me/rerere/rikkahub/data/sync/importer/RpHubSnapshotMigration.kt`：按稳定 ID 幂等合并；每个角色只绑定自己的世界书，重复导入不重复建卡；会话 ID 冲突时保留本地。
- `LuzzyConfigMigration` 导入 `.zip` / `rikka_hub.db` 时，只写入本轮实际新建的会话所对应的记忆；会话 ID 已存在于本机时连同其记忆一起跳过，避免记忆挂到本机旧会话上。记忆的 `assistantId` 会随角色 ID 重映射同步改写（`selectImportedMemories`，测试见 `LuzzyConfigExtractTest`）。

唯一入口：设置 → 数据设置 → 配置迁移；关于页不再保留第二个迁移入口。

快速入门页同时提供“从 LuzzyRP 导入”“从 RikkaHub 导入”和“手动选择 RikkaHub 备份”。LuzzyRP 优先读取实时 ContentProvider 快照，失败后再扫描本机快照；RikkaHub 优先扫描本机数据库/备份，扫描不到时才要求手动选择。扫描根 `Android/data/me.rerere.rikkahub*` 必须归类为 RikkaHub，`com.luzzymeow.luzzyrp.rikkahub*` 才是 LuzzyRi；不要把官方 RikkaHub 误判为 LuzzyRi。

- 首选实时直读：LuzzyRP 与 LuzzyRi 启动、设置变更、聊天写入后都会自动写交接快照，对方通过 `content://<applicationId>.migration/snapshot` 读取；不需要用户去另一侧手动导出，也不需要“所有文件访问”。
- 页面会把 LuzzyRP 与 LuzzyRi 的实时快照直接列成可点条目；`LocalImportScanner.listLiveSnapshots` 负责枚举，`findRpHubSnapshotUri` / `findLuzzyRiSnapshotUri` 只做存在性探测。
- 扫描外部存储时覆盖 `Download`、`Documents`、`Android/media`、本应用外部目录，以及 `Android/data/com.luzzymeow.luzzyrp[.debug]`、`Android/data/com.luzzymeow.luzzyrp.rikkahub[.debug]` 的 `files` 与 `cache`；扫描在 IO 线程执行，最多 8 秒 / 6000 个文件，单文件上限 512 MB。
- “授权文件夹扫描”使用 SAF `OpenDocumentTree`，用户只授权下载或文档目录即可扫描，不依赖“所有文件访问”；授权全盘权限后额外出现全盘扫描入口。
- 快照按文件头 `"luzzyrp-snapshot"` 识别，不依赖文件名；`luzzyri_snapshot.json` 归为 LuzzyRi，`luzzyrp_snapshot.json` 归为 LuzzyRP。`rikka_hub.db` 等 SQLite 文件按 16 字节文件头识别，可直接导入聊天、消息节点与 RP 记忆；备份 zip 内的嵌套 `rikka_hub.db` 与 `settings.json` 同样可读。
- 扫描根包含官方 RikkaHub 的 `Android/data/me.rerere.rikkahub[.debug]`；该目录归为 RikkaHub 来源，不会被误判成 LuzzyRi。
- RikkaHub 备份按 ID 合并模型商、角色卡、预设、世界书、MCP、标签与快捷消息，不覆盖现有数据；导入的角色卡若引用不存在的模型会回退到全局默认。
- 通用 RikkaHub 备份导入的每个新角色卡都会套用 `withRpCardDefaults()`：加入 `RpGrep` / `RpRandom` 与全部 Luzzy/RP-Hub 预设，不使用全局记忆；新卡不绑定任何 Skill 或快捷消息，只保留并启用它实际引用的世界书。已有本机角色重复同步时使用 `clearUserFeatures = false`，不覆盖用户后来配置的 Skill 与快捷消息。
- 先导入 RikkaHub 再导入 LuzzyRP 时，两套角色卡/世界书/会话共存；LuzzyRP 角色只绑定它自己的世界书，RikkaHub 角色原有绑定不变。
- ID 冲突边界：导入的助手/世界书/预设与本地 ID 相同但内容不同，会保留本地原对象，并为导入项生成新 ID；助手和会话对世界书、预设的引用会同步重映射到新 ID。内容完全相同则不重复创建。
- LuzzyRP 快照重复导入会刷新角色设定、初始消息、头像和它自己的世界书内容，但不会覆盖本机已有聊天与记忆；同一角色只绑定它自己的那本世界书。

`Screen.SettingMigration` 必须保留 `@Serializable`；缺失时导航会抛 `Serializer for class 'SettingMigration' is not found`，这是 `report.txt` 里授权后崩溃的根因。全文件权限说明与设置页顶部气泡尚未接入，当前权限入口仍在迁移页内部。

LuzzyRi → LuzzyRP 方向由以下文件实现：

- `app/src/main/java/me/rerere/rikkahub/data/sync/exporter/RpHubSnapshotWriter.kt`：生成同一 `luzzyrp-snapshot` 结构（角色、世界书、分支聊天、记忆、供应商、用户设定）。
- `app/src/main/java/me/rerere/rikkahub/data/sync/exporter/RpHubSnapshotPublisher.kt`：启动、设置变更和聊天写入后防抖写入 `Android/data/<applicationId>/files/LuzzyRi/luzzyri_snapshot.json`。
- `app/src/main/java/me/rerere/rikkahub/data/sync/exporter/LuzzyRiSnapshotProvider.kt`：`${applicationId}.migration` 只读 Provider，仅允许 `com.luzzymeow.luzzyrp[.debug]` 读取。
- `app/src/test/java/me/rerere/rikkahub/data/sync/exporter/RpHubSnapshotWriterTest.kt`：校验生成结果能被 `RpHubSnapshotReader` 读取。

LuzzyRP 侧设置 → 高级设置 → 备份与转移 → “从 LuzzyRi 直接导入”会调用原生桥读取该快照；
重复导入只更新角色设定与世界书，已有聊天和记忆不会被覆盖。

角色卡记忆严格按 `assistantId` 隔离：`Assistant.memoryId` 与 `AssistantDetailVM.memoryIdOf` 只返回角色卡自身 ID，不再回退 `__global__`；助手记忆页已移除“全局记忆”开关，加载时把历史 `useGlobalMemory=true` 归一化为 `false`。RP 记忆本身按 `conversationId` 隔离。

### 8. 版本和品牌

- `app/build.gradle.kts`：applicationId、versionCode、versionName
- `app/src/main/res/values/luzzyrp_strings.xml`、`values-zh/luzzyrp_strings.xml`：LuzzyRP 新增 UI 文案

关于页只展示版本号，不再保留长按进入 `Screen.Debug` 的隐藏入口；正式包不应出现 “Debug Mode” 页面。

`DebugPage`、`DebugVM`、`Screen.Debug`、`ExtensionsPage`、`AssistantExtensionsPage`、`Screen.Extensions`、`Screen.AssistantInjections` 已删除，预设 / Skills / 工作区 / 快捷消息直接挂在设置页与助手页根菜单。关于页标题使用 `stringResource(R.string.app_name)`（`LuzzyRi`），GitHub 与 License 指向 `https://github.com/LuzzyMeow/LuzzyRP`。

默认供应商与推荐供应商列表已清空（`DEFAULT_PROVIDERS`、`RECOMMENDED_PROVIDERS` 均为空），新安装不再预置任何供应商；旧内置供应商只在“无模型且无 API Key”时清理，已有用户配置保留。设置页图标：记忆系统使用 `Book02`，供应商使用 `Brain02`，不要再让两者撞图标。

用户可见品牌统一为 `LuzzyRi`：快速入门、分享文案、Web 服务名、默认文件名、User-Agent、MCP 客户端名、无障碍服务名和 NSD 服务名都不再出现 `RikkaHub`。`app/src/main/res/**/strings.xml` 中执行 `rg -n 'RikkaHub' app/src/main/res -g 'strings.xml'` 应无结果；只有 `luzzyrp_strings.xml`、`LocalImportScanner` 和迁移页中“导入 RikkaHub 备份/数据”这类外部来源文案保留 `RikkaHub`。

中文界面把角色卡对象统一称为“角色”，不再使用“助手”：新建弹窗、角色设置、搜索、侧边栏、分享、快捷设置和记忆页文案都以 `values-zh/strings.xml` / `values-zh-rTW/strings.xml` 为准；内部代码与消息角色字段仍保留 `assistant` 命名。

### 9. 默认字体与占位符

- `app/src/main/res/font/alibaba_puhuiti_{regular,medium,bold}.ttf`：从仓库根目录 RP-Hub 子工程的 woff2 转出的阿里巴巴普惠体 3.0，三个字重。
- `app/src/main/java/me/rerere/rikkahub/ui/theme/AlibabaPuHuiTi.kt`：`FontFamily` 定义。
- `app/src/main/java/me/rerere/rikkahub/ui/theme/Type.kt`：`Typography(AlibabaPuHuiTi)`，全应用 Material3 排版默认字体。
- `app/src/main/java/me/rerere/rikkahub/ui/theme/ChatFont.kt`：聊天字体 `DEFAULT` 与自定义字体加载失败时回退到普惠体。
- `app/src/main/java/me/rerere/rikkahub/ui/components/richtext/RichMessageContent.kt`：HTML 面板 WebView 通过 `shouldInterceptRequest` 从 `res/font` 提供 `PANEL_FONT_URL`，CSS 使用 `"LuzzyPuHuiTi"`；WebView 仍保持 `allowFileAccess=false`、`allowContentAccess=false`、`blockNetworkLoads=true`，不要为了字体放开这些开关。
- `app/src/main/java/me/rerere/rikkahub/ui/components/message/ChatMessage.kt`：`replaceDisplayPlaceholders` 在渲染时把 `{{user}}` / `{{char}}` 替换为当前用户昵称与角色名，存储原文不改；与 RP-Hub 的 `replaceUserNamePlaceholder` 行为一致。

修改默认字体时，三个字重文件与 `R.font.*` 引用要一起更新；只改 `Typography` 不会影响聊天正文，聊天正文走 `LocalChatFontFamily`。

### 9.1 正则高亮与界面偏好页

- `app/src/main/java/me/rerere/rikkahub/ui/components/richtext/BracketHighlight.kt`：成对符号高亮。默认覆盖 `"" “” 「」 『』 【】 （） [] <> 《》`；`resolveBracketHighlightColor` 只使用用户手选颜色，未设置时用默认橙 `#F59E0B`，不做任何自动换色或对比度调整。
- `MarkdownBlock` 新增 `enableBracketHighlight` 参数，默认 `false`。只有助手正文（`ChatMessage.kt` 的两个 `RichTextContent` 调用）与译文（`ChatMessageTranslation.kt`）传 `true`；思考过程（`ChatMessageReasoning.kt`）、用户气泡、工具输出和 HTML 面板都不传，确保高亮不进入思考内容和用户发言。
- 设置项位于 `DisplaySetting.enableBracketHighlight`（默认开）与 `DisplaySetting.bracketHighlightColor`（默认 `0xFFF59E0B`），随 `displaySetting` JSON 一起持久化。
- 设置区块直接放在现有 `SettingPreferencesUIPage.kt` 的“界面偏好设置”页内，不要另开第二个界面偏好设置页或第二条入口。色板只有 5 个色相拉开的预置色，不提供 HSL 拖拽。文案在 `res/values/luzzyrp_strings.xml` 与 `values-zh/luzzyrp_strings.xml`。
- 新增或调整高亮范围时，只改上述两个调用点；不要在 `MarkdownBlock` 里无条件开启，否则会污染思考过程与用户消息。

### 10. 角色头像背景与头像位置

- `app/src/main/java/me/rerere/rikkahub/data/model/Assistant.kt`：`useAvatarAsBackground` 默认 `true`；未单独设置聊天背景时，用当前角色头像作为聊天背景。
- `Assistant.useAssistantAvatar` 默认 `true`：新建角色使用角色头像和名字，不再默认使用模型头像；酒馆/PNG 导入与 RP-Hub 快照导入的新角色同样启用。已有角色保存的布尔值不因默认值变化而被重写，用户仍可在基础设定页关闭。
- `app/src/main/java/me/rerere/rikkahub/ui/pages/chat/Background.kt`：背景图使用 `ContentScale.Crop` 居中裁切并轻度模糊，任意比例图片都能铺满；渐变遮罩保持原样。
- `app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantBasicPage.kt`：新增“使用角色头像作为聊天背景”开关与“调整头像位置”按钮。调整复用 `ImageCropDialog`，确认后必须在裁剪回调内同步复制临时文件再更新头像；裁剪器会在回调返回后立即删除临时文件，异步复制会丢失结果。

### 11. 预设、世界书与角色工具入口

- `app/src/main/java/me/rerere/rikkahub/ui/pages/extensions/PromptPage.kt`：预设页标题只显示“预设”，世界书页只显示“世界书”；页面用 `initialTab` 直接打开对应页，不再在顶部并排显示两个标签，也不要把两类内容混在同一页。
- `PromptPage.kt` 的 `ModeInjectionTab` 只接收 `LuzzyPresetRules.visible(...)`；保存时把隐藏的第二/第三人称原样拼回，避免编辑一次就丢失隐藏预设。
- `PromptPage.kt` 的 `LorebookEditSheet`：启用开关关闭时清空所有角色对本书的绑定；新增“启用角色卡”列表，只显示带头像的角色卡；点击卡片即绑定该书并把 `enabled` 置为 `true`；一本书可以绑定多张角色卡。
- `app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantLocalToolPage.kt`：角色卡工具页是唯一绑定入口，包含 Code、RP（关键词检索条数与随机生成）、预设、世界书、快捷消息、Skill 六个可折叠组；RP 组和关键词检索都必须支持折叠。
- `app/src/main/java/me/rerere/rikkahub/ui/pages/assistant/detail/AssistantDetailPage.kt`：删除“角色绑定”入口；联网搜索行只有标题/描述点击跳转 `Screen.SettingSearch`，Switch 才切换 `enableWebSearch`。
- `AssistantExtensionsPage.kt`、`Screen.AssistantExtensions`、`Screen.AssistantInjections` 已删除，不要恢复。
- `Assistant.rpToolsDefaultVersion` 用于一次性把 `RpGrep` / `RpRandom` 加入已有助手的本地工具列表；`rpGrepResultCount` 控制关键词检索条数（5–10），由 `LocalTools` 传给 `RpGrepContext`。
- 工具调用策略的“强制”作用于每次生成的首步：`ChatRequestFactory.resolveToolChoice` 只在当前最后一条消息是带工具调用的助手消息（同轮工具结果继续）时回到 `AUTO`，不能按整段历史里是否出现过工具调用判断，否则同一会话第二轮起会悄悄失效。压缩摘要等辅助请求固定 `AUTO`。
- `app/src/main/assets/builtin_skills/skill-creator/SKILL.md` 已删除；应用不再随包附带内置 Skill。

### 12. 启动与会话恢复

- `RouteActivity.kt` 启动时优先读取 `lastConversationId`，随后用 `ConversationRepository.getLatestConversationWithMessages(assistantId)` 校正到当前角色真正有消息的最新会话；没有历史消息时才创建新会话。
- 侧边栏切换角色、角色详情“聊天记录”和启动恢复都使用同一个 `getLatestConversationWithMessages`，不要退回 `getRecentConversations(..., 1)`，否则会打开只剩空壳的最新记录。
- “启动时新建对话”设置项及 `create_new_conversation_on_start` 启动分支已移除；新聊天仍通过输入框/“新建”入口主动创建。
- 启动校正必须等 `settingsStore.awaitLoaded()` 拿到真实 `assistantId`；不能用占位设置的 assistantId，否则会按错误角色选会话。
- 通过 `conversationId` Intent 打开指定会话时，启动校正必须跳过，不能再用“当前角色最新会话”覆盖用户/通知指定的目标。
- 会话加载完成前，标题显示 `luzzy_chat_loading_conversation`，正文区显示居中加载圈，不要显示“新聊天”空页；`ChatVM.conversationLoaded` 来自 `ConversationSession.initialized`，加载完成后才渲染 `ChatList`。
- `ChatService.loadConversation` 对已有 `config` 的会话不再等待设置读盘，先返回数据库内容；设置加载完成后再在 `initializeConversation` 里补 `bindConfig`。`config == null` 的旧会话仍必须等真实设置，避免把占位配置写进会话。
- `ChatPage.kt` 在首次进入会话且没有指定 `nodeId` 时，先定位末尾，再以 150ms / 350ms 间隔最多校正 10 次；只在自动滚动开启且 `isScrollInProgress == false` 时执行。长会话的 Markdown/HTML 高度晚于首帧测量，只滚一两次会停在用户消息处，让最后一条回复留在输入框下方。
- `ChatList.kt` 监听最后节点 ID 变化，新回复到达后延迟 250ms / 900ms 两次校正到底部；首帧不要无条件滚底，否则会覆盖指定 `nodeId` 的跳转。
- 发送消息后不再把用户消息置顶：`ChatPage.onSendClick` / `onLongSendClick` 调 `ChatScrollAnchorState.followLatest()` 清掉锚点，`ChatList` 的“新最后节点 → 滚到底”逻辑随即接管。`anchorTurnOf` 仍用于重新生成时定位到那一轮，不要一并删掉。
- 打开会话后“只有头像/角色名、正文空白”不是数据丢失，而是首帧内容高度尚未测量完就停在末尾。修复必须保留上述延迟校正；不要再把 HTML 测量的物理像素直接当 dp。

### 13. 供应商双 APP 实时同步

- `app/src/main/java/me/rerere/rikkahub/data/sync/provider/ProviderSyncCodec.kt`：把可同步的 `ProviderSetting.ApiKey` 编码成 RP-Hub 可解析的 JSON；`ProviderSyncPatch` 支持 `providers` 与 `deleted`，按 ID 或 baseUrl 更新，缺失项创建 OpenAI/Google/Claude。
- `app/src/main/java/me/rerere/rikkahub/data/sync/exporter/LuzzyRiSnapshotProvider.kt`：除 `/snapshot` 外，`call("get_providers")` 返回当前供应商 JSON，`call("set_providers")` 应用 RP-Hub 补丁。只允许 `com.luzzymeow.luzzyrp` 及其 `.debug` 调用。
- RP-Hub 侧：`ProviderSyncBridge.kt` 通过 ContentResolver 调用上述方法；`app.js` 每 2.5 秒读取一次，把 LuzzyRi 供应商合并为 `luzzy:<id>` 选项。
- 预设供应商：RP-Hub 的 `apiProviderOptions` 是预设来源，补丁必须全量携带，即使 Key 为空；LuzzyRi 侧按 baseUrl 匹配，缺失才创建，避免重复。读取签名变化（新增、删除、Key/URL/模型变化）时也触发一次全量回写，因此 LuzzyRi 删除预设供应商后会重新补齐，LuzzyRi 从上一次不可用恢复时也会立即补齐。
- Key 清空：RP-Hub 清空 Key 会随补丁写入 LuzzyRi；LuzzyRi 清空 Key 后，RP-Hub 在 8 秒推送保护窗口之外的下一次轮询清空本地 Key，避免把刚推送尚未落盘的 Key 误判为远端清空。
- 新增/删除：LuzzyRi 新增的供应商以 `luzzy:` 选项出现在 RP-Hub；LuzzyRi 删除后 RP-Hub 轮询会移除该选项、清理对应本地 Key，并在该供应商正被选中时回退到自定义供应商。RP-Hub 新增自定义供应商会写入 LuzzyRi；清空自定义地址时补丁带 `deleted: ["rp-hub-custom"]`。
- 单端可用：LuzzyRi 不调用 RP-Hub；RP-Hub 的 `readProviders` 在 LuzzyRi 不存在或调用失败时返回空字符串，而不是空数组，`app.js` 收到空字符串会跳过合并与回写，内置供应商列表和 Key 必须保持原样。LuzzyRi 单独运行时也完整支持自己的供应商与模型。
- `RpHubSnapshotMigration` 不再导入 `snapshot.providers`；LuzzyRP 数据迁移只同步角色、世界书、会话与记忆，供应商交给实时通道。

### 14. 默认角色与输入法

- `DEFAULT_ASSISTANTS` 为空，两个旧内置助手只作为 `LEGACY_DEFAULT_ASSISTANT_IDS` 在归一化时删除；新安装不创建任何强制默认助手。
- 助手列表为空时 `getCurrentAssistant()` 返回一个不落盘的临时 `Assistant`，避免启动、侧边栏和会话创建路径崩溃；用户需要从助手页新建或导入第一个角色卡。
- 输入框聚焦只使用系统当前默认输入法，不调用 `keyboardController.show()`、`showInputMethodPicker()` 或 `switchToNextInputMethod()`；发送消息时仍可主动隐藏键盘。

### 15. 记忆计数与长会话窗口

- 助手卡片上的“记忆: N”来自 `RpMemoryDAO.observeCountsByAssistant()`，统计 `rp_memory_entries`，不再用旧 `memory_file` 文件数；RP 记忆启用时即使角色没有记忆也显示 0。
- RP 记忆正文、总结、向量和召回始终按 `conversationId` 隔离；聊天页通过 `RpMemoryRepository.observeForConversation()` 只订阅当前会话，助手卡片上的数字只是该角色所有会话的汇总，不代表跨会话共享上下文。
- 聊天页顶栏菜单显示“记忆 · N”，侧边栏显示“当前会话记忆 / 当前会话有 N 条记忆”；两者打开 `Screen.ConversationMemory`，默认定位到当前会话。
- 记忆页的 `MemorySettingsVM` 会把当前 `conversationId` 一并加载，即使该会话没有记忆也会出现在“会话”下拉中；不要只从已有 `rp_memory_entries` 的会话生成选项。
- `ChatPage` 首次只把最近 50 个消息节点交给 `LazyColumn`；滑到窗口顶部后再向更早方向扩展 30 条，并用滚动锚点保持当前位置。完整会话仍保留给 RP 记忆、压缩和模型上下文使用，不能为了窗口化删改数据库消息。
- `[M#]` 弹窗打开和关闭时主动清理聊天输入框焦点，避免 `ModalBottomSheet` 留下焦点但 IME 不显示的残留状态。
- 联网搜索设置位于角色“工具列表”页内，不在助手详情首页重复显示；开关写回 `Assistant.enableWebSearch`，点击标题或说明仍跳转 `Screen.SettingSearch`。

### 14. 占位符、括号高亮与系统图片工具

- `app/src/main/java/me/rerere/rikkahub/ui/components/message/ChatMessage.kt`：主正文、译文和 `<img="名称">` 占位符都在显示端替换；主正文与译文共用 `replaceDisplayPlaceholders`。不要改存储原文，否则重新翻译或切换角色名后无法恢复。
- `app/src/main/java/me/rerere/rikkahub/ui/components/message/ChatMessageReasoning.kt`：思考内容也替换 `{{user}}` / `{{char}}`，避免只修正文后思考块仍露出占位符。
- `app/src/main/java/me/rerere/rikkahub/utils/CharacterCardImageAssets.kt`：旧角色卡没有 `Assistant.imageAssets` 时，从当前背景/头像 PNG 的 `ccv3` 与 `chara-ext-asset_:N` 反向解析；先只读 JSON 建立名称到资源索引的映射，再按消息实际请求的表达式名解出对应 WebP，写入应用 `files/card-image-assets`，不会一次解码全部资源。随后把 `<img="名称">` 直接拆成 `UIMessagePart.Image`。不要继续依赖 Markdown 图片语法作为唯一渲染路径。
- `app/src/main/java/me/rerere/rikkahub/utils/PngCharacterCardReader.kt`：`readTextChunks` 支持保留过滤器；旧卡解析只保留角色 JSON，取图时只保留请求的 `chara-ext-asset_:N`，并完整跳过 PNG CRC，避免大卡在手机上一次占用过多内存。
- `app/src/main/java/me/rerere/rikkahub/ui/components/richtext/BracketHighlight.kt`：默认高亮 `""`、`“”`、`「」`、`『』`、`【】`、`（）`、`[]`、`<>`、`《》` 及符号本身，使用橙色；背景与橙色过近或对比度不足时切换紫色。代码块、行内代码、HTML 标签和 Markdown 链接不参与高亮。
- `app/src/main/java/me/rerere/rikkahub/ui/components/richtext/ChatBackgroundColor.kt`：从当前角色背景/头像采样平均色，并近似计入背景透明度和遮罩；聊天页通过 `LocalChatBackgroundColor` 把有效背景色传给 Markdown 渲染，实际渲染路径在 `Markdown.kt`。
- `app/src/main/java/me/rerere/rikkahub/data/ai/tools/ShowImageTool.kt`：系统级 `show_image` 工具，不在角色工具列表里；支持 http(s)、data:image、content://、file:// 和存在的绝对路径，执行结果显示 `UIMessagePart.Image`。
- `ChatMessage.kt` 与 `ChatMessageTranslation.kt` 会把正文、译文中的占位符转成同一套 Image parts；`ChatMessage.kt` 会把 `show_image` 的输出图片提升到正文内容区，`ChatMessageTools.kt` 不再在工具折叠卡片里重复显示该图片；工具调用本身仍保留，便于审计。
- 带 HTML 面板的消息不能整段走 Markdown 图片 fallback：BetterText 会把 `file:///...` 图片地址解析成 `#`，并留下有尺寸但没有内容的 ImageView。`splitCardImagePartsAcrossHtml` 先用 `splitRichSegments` 按 HTML 段切开，再对 HTML 外的 Markdown 段直接生成 Image part；`ChatMessageCardImageTest.splitsCardImagesAroundHtmlPanels` 覆盖这一场景。

## 设备验证记录（2026-11-30）

以下结果来自已授权手机 `25098PN5AC`（ADB 序列号 `df97f3c4`，Android 17 / SDK 37），覆盖安装前已备份应用数据到 `D:\.Luzzy\Temp\luzzyrp-device-test-20261130`。

- 覆盖安装后角色卡、会话与记忆均保留；启动进入既有会话正常。
- LuzzyRi 迁移页直读 LuzzyRP 实时快照，导入结果为角色 3、世界书 3、会话 3、记忆 53、供应商 4（该记录发生在供应商停同步之前；当前 `RpHubSnapshotMigration` 不再导入供应商）。
- 读库校验：3 个角色各绑定且仅绑定 1 本世界书；会话 `lorebook_ids` 与角色 `lorebookIds` 一一对应；`useGlobalMemory` 全为 `false`；RP 记忆按 `assistant_id` / `conversation_id` 隔离。
- 工具列表含“工具调用策略（自适应 / 强制）”，`Code` 组可收缩；`RP` 组折叠与关键词检索折叠是 2026-11-30 工作树改动，尚未真机验证。
- 扫描全部 dex 与 APK 原始字节，无 `Debug Mode`、`DebugPage`、`ExtensionsPage` 残留。
- 默认字体已切换为阿里巴巴普惠体，聊天正文与设置页均已按该字重渲染；开场白里的 `{{user}}` 在真机上渲染为当前用户名“沐梓溪”，存储原文未改写。
- 角色头像背景已在真机验证：聊天页会以裁切铺满方式显示当前角色卡图片；基础设定页可见“使用角色头像作为聊天背景”开关与“调整头像位置”；裁剪对话框可正常打开。保存链路的临时文件竞态已在 1.0.5 起修复，`1.0.10` 已安装待用户复核。
- `1.0.18` 已在真机验证：含“003号别墅 · 门禁状态更新”的 HTML 面板完整显示表头、标题与正文，宽度自适应；旧迁移消息的“思考内容”块显示在正文前；冷启动回到当前角色有消息的最新会话。
- `1.0.19` 已在真机验证：覆盖安装后强停冷启动，约 3 秒与 7 秒截图均能看到最后一条 AI 回复正文，7 秒时列表已贴底；不再出现只显示头像/角色名、正文空白。其他会话与角色切换待复测。
- `1.0.20` 已在真机验证：冷启动 1.5 秒显示“正在加载聊天记录…”加载圈（不再是“新聊天”空页），4.5 秒显示既有会话正文并贴底；通过 `conversationId` Intent 冷启动打开 `42d007f1` 会话，加载后显示该会话最后一条回复，没有被 `lastConversationId` 覆盖；切换到 `La Thalassa` 后自动打开其最近会话并显示正文；上翻到最早剧情，韩文开场、用户“2”和第一段剧情均完整显示；新建 `La Thalassa` 聊天会带出导入的韩文开场白，不是空聊天。Milian 会话 107 条消息的冷启动加载约 3–4 秒，加载态期间不显示空白。
- `1.0.22` + RP-Hub `2.0.6.6` 已在真机验证供应商互通：RP-Hub 给 DeepSeek 输入 `skTEST123` 后 LuzzyRi 的 `settings.preferences_pb` 立即出现该 Key，LuzzyRi 回读后 RP-Hub 显示 9 位掩码；清空 RP-Hub Key 后 LuzzyRi 的 DeepSeek `apiKey` 回到空字符串（测试 Key 已清理）。向 LuzzyRi 写入 `Sync Test` 供应商后 RP-Hub 供应商列表出现该项，`deleted:["sync-test"]` 后两端同时移除。
- `1.0.22` 真机确认记忆页：增强模式下拉、保留 20 楼、当前会话压缩预测卡显示 `25117 → 16336 字`、`约 12558 → 8168 tokens`、压缩率 `35%` 与“保留最近 20 条消息原文”；时间线显示单条 `M20 · 1362 → 281 字 · 已向量化`。
- `1.0.23 / 24` 构建成功并已真机覆盖安装；`ProviderSyncCodecTest` 6 个用例通过（更新、创建、导出过滤账号凭据、删除、清空 Key、保留模型元数据）。该版本新增：RP-Hub 读取签名变化时全量回写预设供应商、LuzzyRi 清空 Key 的反向传播、LuzzyRi 不存在时返回空字符串并跳过同步、世界书角色行点击切换。
- `1.0.23` 真机验证：RP-Hub 首次就绪后 LuzzyRi 供应商页出现 STA1N API、DeepSeek、OpenRouter、SiliconFlow 四个预设；DeepSeek 回写 3 个模型，设置页“请配置 API 和模型”警告消失。
- `1.0.23` + RP-Hub 内部构建（当时编号 `2.0.7.1`，后按上游规则统一为 `2.0.6.x`）真机验证供应商新增/删除双向同步：在 LuzzyRi 新增 OpenAI 供应商 `SyncProbe`（`https://api.openai.com/v1`）并保存后，RP-Hub 供应商列表出现同名项；在 LuzzyRi 删除后，RP-Hub 下一次轮询同步移除，两端均无 `SyncProbe` 残留。
- `1.0.23` 的 JVM 回归测试已通过（含 HTML 切分、Milian 导入、预设、迁移、本地导入、供应商同步、记忆共 47 项）；同时修正了仍假设快照导入供应商的旧测试，改为验证快照不会覆盖实时供应商。
- `1.0.24 / 25` 构建成功并已真机覆盖安装；修复 `SettingsNormalization` 先补隐藏的第二/第三人称、导致首次安装误判为已有 Luzzy 预设的问题，现在首次初始化会完整加入破限、4 条破限预注入、RP-hub预设、Luzzy，并隐藏第二/第三人称。`SettingsStoreTest` 的首次预设断言已单独通过。
- 额外运行 `SettingsStoreTest` 全类时，Windows 上另有 8 项因 DataStore 临时文件改名锁失败；首次预设断言和 Android 真机启动均通过，未把这 8 项计入应用回归。
- `1.0.23` 真机验证预设页：只显示破限、4 条破限预注入、RP-hub预设、Luzzy；无第二/第三人称、无 COT、无 Learning Mode。
- `1.0.23` 真机验证世界书页：列表与预设页分离；Milian 世界书只勾选 Milian，La Thalassa 世界书只勾选 La Thalassa；点击角色行可切换并自动打开启用，关闭启用后取消全部角色绑定。
- `1.0.23` 真机验证工具页：Code / RP / 预设 / 世界书 / 快捷消息 / Agent Skills 均可折叠；RP 组展开后“关键词检索”可单独展开并显示“每次检索条数 5 条”；角色详情无独立“角色绑定”页。
- `1.0.23` 真机验证搜索跳转：角色设置页点击“联网搜索”标题进入搜索服务页，Anysearch 为唯一内置服务，Switch 仅切换开关。
- `1.0.23` 真机验证迁移页：设置页只有“数据设置 → 配置迁移”一个入口；页面列出 RikkaHub、LuzzyRP 实时快照、授权文件夹扫描、扫描本机与候选文件；全文件权限卡片在设置页顶部与迁移页内均可点击跳转。
- `1.0.23` 真机验证早期剧情：La Thalassa 与 Milian 两个迁移会话上翻到最早消息均完整显示开场白、用户输入、正文与思考块，没有空白节点。
- `1.0.23` 真机验证记忆页：增强模式下拉、保留 20 楼、压缩预测 `25117 → 16336 字`、`约 12558 → 8168 tokens`、压缩率 35%，时间线单条 `M20 · 1362 → 281 字 · 已向量化`。
- 同上版本验证单端降级：临时禁用 LuzzyRi 6 秒后，RP-Hub 已打开的供应商列表仍保留 STA1N API、DeepSeek、OpenRouter、SiliconFlow 和自定义入口；随后立即恢复 LuzzyRi，证明同步不可用时 RP-Hub 仍能独立工作。
- HTML 面板 WebView 的字体拦截逻辑已接入；字体加载失败时会回退 `sans-serif`，不影响面板显示。
- 真实模型调用（逐轮总结、embedding）与 Milian 通过系统文件选择器的完整导入流程标记 `NOT_RUN`。
- RP-Hub 同一内部构建的角色卡 JSON / PNG / 全部分支聊天记录完整 UI 导出已真机验证，文件均落在 `/sdcard/Download/LuzzyRP/`。

## 2026-12-01 静态验证（1.0.29 / 30）

以下结果来自最终构建、JVM 测试和 APK 静态检查；同一版本的动态验证见下一节。

- `:app:assembleGithubDebug` 构建成功；APK 为 `app/build/outputs/apk/github/debug/app-github-universal-debug.apk`，大小 `83,934,385` bytes，SHA256 `B85B1446B8496E7203A6BBD9254D905937D0EAD4B880D4EAA60B0869C83C9E10`。
- `aapt2 dump badging` 确认包名 `com.luzzymeow.luzzyrp.rikkahub.debug`、versionName `1.0.29`、versionCode `30`、应用名 `LuzzyRi`、minSdk 26、targetSdk 37。
- 针对性 JVM 测试共 12 个测试类、50 项，0 失败、0 错误、0 跳过：Rich HTML、记忆引用、Milian 导入、预设、角色默认值、空默认助手、RikkaHub 迁移、RP-Hub 快照、本地导入来源、配置提取、快照导出和 RP 记忆。
- 解压检查 APK 的 `classes*.dex` 与 `resources.arsc`，未出现 `DebugPage`、`DebugVM`、`Screen.Debug`、`Debug Mode`、`开发模式`、`ExtensionsPage` 或 `AssistantExtensionsPage`；`assets/builtin_skills/*` 条目数为 0。
- 快速入门搜索说明已修正为“默认使用无需 API Key 的 Anysearch”，中英文资源同步更新，不再把默认搜索写成 Bing。
- 桌面没有 LuzzyRi 或 LuzzyRP 的 APK 副本；`1.0.29 / 30` 只保留构建目录中的产物，并按用户本次要求覆盖安装到手机。

## 2026-12-01 动态验证（1.0.29 / 30）

授权手机 `df97f3c4` 在线，VR 设备 `PA921BMGL3190210G` 全程未执行任何 ADB 命令。`1.0.29 / 30` 使用 `adb install -r` 覆盖安装，角色卡、会话与聊天记录保留。

- 冷启动恢复：强停后启动直接回到当前角色的最新会话，最后一条回复、`[M30]` 标记和快捷回复均正常显示。
- 输入法：系统默认输入法为微信输入法 `com.tencent.wetype`；点击聊天输入框后 `mInputShown=true`、`mIsInputViewShown=true`，没有弹出输入法选择器，也没有切到其他输入法。
- 输入法异常追查：异常现场中聊天 `TextField` 仍有焦点，LuzzyRi `RouteActivity` 是主显示屏焦点窗口，WeType 的 `mInputShown` 与 `mIsInputViewShown` 都为 `true`，但 IME 窗口只报告 151px 高的可见区，画面只有候选/剪贴板浮条，没有键盘键区。系统输入法历史在 13:28:52、13:29:27、13:30:19 记录 `TYPE_SHOW STATUS_TIMEOUT`，失败阶段为 `CONTROLS_CHANGED PHASE_SERVER_GET_CONTROL_WITH_LEASH`。这表明应用和 Compose 已发出显示请求，异常发生在 Android/MIUI Insets 控制权交接或 WeType 输入视图布局阶段。
- 输入法对照：系统设置搜索框和原版 RikkaHub（同机、同 WeType、同为 targetSdk 37）均显示完整键盘；LuzzyRi 进程重新启动后完整键盘恢复，连续 4 次隐藏再点输入框也正常。设备当时已锁定竖屏（`accelerometer_rotation=0`、`user_rotation=0`），因此方向锁本身不能保证修复；当前证据指向与进程/窗口 Insets 状态相关的间歇问题，尚未找到可稳定复现的应用代码差异。
- 记忆引用：点击正文中的 `[M30]` 打开“判断依据”，显示第 30 轮总结、用户原句和角色原句；旧聊天无需重新导入。
- 记忆设置：启用开关、增强模式、总结模型、向量模型、保留 20 楼、压缩预测和时间线正常显示；自定义总结模型旁为下拉箭头，并提供“跟随主聊天模型”按钮，没有清除叉号。
- 记忆写入：全量补录被误触后已立即停止，停止状态显示“补录已停止”。停止前处理了 7 条记忆：总数 35→42、逐轮总结 29→36、已向量化 28→29，M59 已重新总结并向量化；聊天正文、角色卡和会话未被删除。
- 工具页：进入时 Code、RP、预设、世界书、快捷消息、Agent Skills 全部折叠；RP 组展开后“关键词检索”和“随机生成”均开启，关键词检索可继续展开并显示“每次检索条数 5 条”。
- 助手列表：当前只有许星河、Milian、La Thalassa 三张用户角色卡，没有两个旧强制默认助手。
- 预设：破限、4 条破限预注入、RP-hub预设和 Luzzy 全部开启；第二/第三人称仍隐藏。
- 世界书：Milian 只勾选自己的“Milian”世界书；另外两本世界书保持关闭。
- Skill/快捷消息：快捷消息显示“暂无快捷消息，请在快捷消息页创建”；Agent Skills 显示“没有可用的 Skill，前往 Skill 管理安装”。
- 设置菜单：关于区域只有关于、快速入门、请求日志、赞助、分享，没有“使用文档”；分享面板中的文本为 `https://github.com/LuzzyMeow/LuzzyRP`。
- 赞助页：明确显示 Kofi、爱发电和赞助名单属于 RikkaHub 原作者 re-ovo，不是 LuzzyMeow 或 LuzzyRi 二创作者的收入。
- 快速入门：提供从 LuzzyRP 导入、从 RikkaHub 导入、手动选择 RikkaHub 备份；联网搜索显示“当前：Anysearch”。
- 搜索服务：Anysearch 为当前唯一启用的服务；新增菜单中 Anysearch 置顶，其后有 Bing、RikkaHub、智谱、豆包、Tavily、Exa、SearXNG、LinkUp、Brave、秘塔。Anysearch 配置页支持留空 API Key 的匿名访问，也提供可选 API Key。
- 搜索实测：测试查询 `openai` 返回 `https://openai.com/` 与 Wikipedia 等结果；配置页同时提供匿名访问和可选 API Key，本次没有修改或保存任何 Key。
- HTML 面板：在“搜索消息 → 所有助手”中搜索 `FEVER NAP`，进入 La Thalassa 历史消息后，费用小票 HTML 面板完整显示标题、台位、单号、价格、分割线和备注；浮动定位按钮正常，面板下方正文继续渲染，没有只剩表头或被撑成空白。
- 本轮未动态验证：首次用户名引导（现有用户名非空，未清空用户资料）、真实新回复中的“记忆嵌入”工具节点（未向现有 RP 会话追加新生成）以及重复导入边界；对应代码与 JVM 测试已静态覆盖，运行时项保持 `NOT_RUN`。

## 2026-12-02 动态验证（1.0.37 / 38）

授权手机 `df97f3c4` 在线；VR 设备 `PA921BMGL3190210G` 未执行任何 ADB 命令。`adb install -r` 覆盖安装 `1.0.37 / 38`，原有角色卡、会话和聊天记录保留。

- 复现数据：Aiden 会话 `323379a6-aa5a-41f2-8e27-f6bffe0dc4db` 第 3 个节点正文以 `【第1日 15时】\n\n<img="AidenComprian bowing">` 开头，后面还有 HTML 传单面板。
- 根因：消息同时包含 HTML 和 `<img>` 时，旧逻辑跳过 Image part 拆分，走 Markdown 图片；BetterText 把 `file:///.../357616062_21.webp` 解析成 `#`。UI 层级里 `ImageView` 有 `390×390` 边界和 `AidenComprian bowing` 描述，但实际没有像素。
- 修复：`ChatMessage.splitCardImagePartsAcrossHtml` 按 `splitRichSegments` 的 HTML 段边界拆分，HTML 外占位符直接生成 `UIMessagePart.Image`；新增 `ChatMessageCardImageTest.splitsCardImagesAroundHtmlPanels`。
- 真机结果：覆盖安装后回到同一会话，`【第1日 15时】` 后显示 Aiden `bowing` 角色图，不再出现空白图片框；截图位于 `D:\.Luzzy\Temp\luzzy-20261202\screen-top.png`。
- `ChatMessageCardImageTest`、`MilianCardImportTest` 通过；`:app:assembleGithubDebug` 成功。APK 大小 `84,001,965` bytes，SHA256 `EA2E40C64382CEFBAEA7DE4D3CA8EBDE73DA7C76C91837CCEB436A6A245A1133`。
- `aapt2 dump badging` 与设备 `dumpsys package` 均为 versionName `1.0.37` / versionCode `38`；桌面没有 APK 副本。
- APK 解压扫描未发现调试入口字符串；`assets/builtin_skills` 文件数为 0。

## 2026-12-02 Release 发布（v2.0.6.7）

- 标签 `v2.0.6.7` 指向单 `main` 合并后的发布提交；仓库不再保留 `rp-hub` / `rikkahub` 远程分支。
- GitHub Release：`https://github.com/LuzzyMeow/LuzzyRP/releases/tag/v2.0.6.7`。
- 资产：`LuzzyRi-1.0.38-debug.apk` 与 `LuzzyRP-2.0.6.7-debug.apk`，均为 debug 包。
- 早期内部编号 `2.0.7.x` 未对外发布，已按“前三段跟随上游 `2.0.6`”的规则废弃。
- 真机 `df97f3c4` 覆盖安装后 `dumpsys package` 为 LuzzyRP `2.0.6.7 / 30`、LuzzyRi `1.0.38 / 39`，与 Release 资产一致；`run-as` 可见 RP-Hub `files/rphub` 与 LuzzyRi `files/current.db` 均保留。
- `Assistant.useAssistantAvatar` 默认 `true`；PNG/酒馆导入和新建角色不再默认使用模型头像，RP-Hub 快照导入的新角色也启用。已有角色保存值不被默认值迁移覆盖。

## 2026-12-02 静态验证（1.0.36 / 37）

用户要求暂不进行 ADB 测试；本轮只做代码链路审查、JVM 测试和 APK 构建。授权手机没有被安装、拉起、截图或修改数据，VR 设备没有执行任何 ADB 命令。

- 根因：旧会话正文与译文都只保存了 `<img="AidenComprian default">` 文本，旧角色卡没有 `imageAssets`；只做 Markdown 替换不会产生真正的图片部件。
- `CharacterCardImageAssets` 改为按来源缓存 PNG 资源索引，只读取当前消息实际请求的 `chara-ext-asset_:N` 并写入 `files/card-image-assets`；`ChatMessage` 与译文统一把占位符拆成 `UIMessagePart.Image`。
- `ChatMessageCardImageTest`、`BracketHighlightTest`、`MilianCardImportTest`（含选择性资源块测试）、`AssistantDefaultsTest` 全部通过；`:app:compileGithubDebugKotlin` 通过。
- `:app:assembleGithubDebug` 成功，APK 为 `app/build/outputs/apk/github/debug/app-github-universal-debug.apk`，大小 `84,001,497` bytes，SHA256 `81714B948DD0857310E1FC5D94B9102D199AC01D999551DC01633C0A9770605C`。
- `aapt2 dump badging` 确认包名 `com.luzzymeow.luzzyrp.rikkahub.debug`、versionName `1.0.36`、versionCode `37`、应用名 `LuzzyRi`、minSdk 26、targetSdk 37。
- 解压扫描 `classes*.dex` 与 `resources.arsc`，未发现 `DebugPage`、`DebugVM`、`Screen.Debug`、`Debug Mode`、`开发模式`、`ExtensionsPage` 或 `AssistantExtensionsPage`；`assets/builtin_skills` 文件数为 0。
- 桌面没有 APK 副本；运行时图片实际显示效果、真实翻译请求后的占位符和模型调用 `show_image` 的位置均未验证，标记 `NOT_RUN`。

## 2026-12-02 静态验证（1.0.35 / 36）

用户要求暂不进行 ADB 测试；本轮只做代码链路审查、JVM 测试和 APK 构建。授权手机仍停留在已安装的 `1.0.34 / 35`，本轮没有安装或修改手机数据。

- 数据库副本确认：Aiden 会话原文和译文都保留 `<img="AidenComprian default">`，旧角色卡 `imageAssets` 为空；因此旧路径只能回退整张卡图片。
- `CharacterCardImageAssets` 增加旧卡背景/头像 PNG 反向解析，`ChatMessage` 与译文渲染改为 `UIMessagePart.Image` parts；新增 `ChatMessageCardImageTest` 覆盖命名资源、回退卡图和无资源保留占位符。
- `BracketHighlightTest`、`ChatMessageCardImageTest`、`MilianCardImportTest`、`AssistantDefaultsTest` 通过；`assembleGithubDebug` 成功，产物版本为 `1.0.35 / 36`。
- 未执行 `adb install`、截图或手机交互；图片实际出现在聊天正文的最终视觉效果仍标 `NOT_RUN`。

## 2026-12-02 动态验证（1.0.34 / 35）

授权手机 `df97f3c4` 在线；VR 设备 `PA921BMGL3190210G` 未执行任何 ADB 命令。`adb install -r` 覆盖安装 `1.0.34 / 35` 后进程仍存活，原有角色卡与会话未被清除。

- 编译：`assembleGithubDebug` 成功；`BracketHighlightTest`、`MilianCardImportTest`、`AssistantDefaultsTest` 通过。
- 版本：设备 `dumpsys package` 显示 `versionName=1.0.34`；桌面没有 APK 副本，产物只在 `app/build/outputs/apk/github/debug/`。
- 静态验证：译文/思考内容走同一占位符替换；角色卡 `data.assets` 与 `chara-ext-asset_:N` 的引用关系已按 Aiden 卡样本核对；`show_image` 已注册进 `ChatToolFactory`，不在角色工具列表。
- 运行时待复核（`NOT_RUN`）：真实翻译请求后的占位符显示、Aiden 卡通过系统文件选择器重新导入后的首图、括号高亮在真机背景上的实际对比度，以及模型实际调用 `show_image` 的输出位置。

## 2026-12-02 动态验证（1.0.32 / 33）

授权手机 `df97f3c4` 在线；VR 设备 `PA921BMGL3190210G` 未执行任何 ADB 命令。`adb install -r` 覆盖安装后版本为 `1.0.32 / 33`，原有角色卡与会话保留。

- 中文文案：侧边栏入口为“角色设置”，角色列表标题为“角色设置”，搜索框提示为“搜索角色”，新建弹窗输入框提示为“角色名称”；`rg -n '助手' app/src/main/res/values-zh/strings.xml app/src/main/res/values-zh-rTW/strings.xml` 无结果。
- 工具策略：`ToolChoiceStrategyTest` 3 个用例通过，覆盖“历史工具调用不阻止下一轮强制”“同轮工具续写恢复 AUTO”“压缩摘要不强制”；`ChatRequestFactory` 已改为按最后一条消息判断，不再扫描整段历史。
- 联网搜索默认值：`AssistantDefaultsTest` 覆盖新建/导入角色 `enableWebSearch=true`，以及已有角色重复同步 `clearUserFeatures=false` 保留用户关闭状态；真机未新建临时角色，避免污染现有数据。
- 版本元数据：`aapt2 dump badging` 确认包名 `com.luzzymeow.luzzyrp.rikkahub.debug`、versionName `1.0.32`、versionCode `33`、应用名 `LuzzyRi`。

## 2026-12-01 完成度状态

`1.0.29 / 30` 是当前安装到授权手机的版本。以下改动已进入工作树并编译通过；标注“真机验证”的项已在真机上确认：

- 预设：第二/第三人称从列表隐藏；Learning Mode/COT 归一化过滤；新增 Luzzy 预设；预设页/世界书页标题拆分（真机验证）。
- 世界书：编辑抽屉新增角色卡绑定；关闭启用清空绑定；导入角色卡时世界书默认启用并只绑定当前卡（真机验证）。
- 工具页：删除角色绑定页；RP 组、关键词检索、预设/世界书/快捷消息/Skill 均可折叠；关键词检索保留条数滑块（真机验证）。
- 助手页：联网搜索标题跳搜索设置，只有 Switch 切换开关（真机验证）。
- 记忆：模式下拉框；总结模型默认跟随主聊天模型；新增会话选择、当前会话压缩预测（原文字数、压缩后字数、压缩率、token 估算、保留楼层）与按会话过滤的时间线；单条记忆按实时消息 ID 计算原文字数（真机验证）。
- 记忆页会话选择器、预测卡和时间线已在 `1.0.23` 真机确认（真机验证）。
- 供应商：清空默认/推荐供应商；旧内置项按无模型无 Key 清理（真机验证）。
- 迁移：关于页重复入口删除；`Screen.SettingMigration` 补 `@Serializable`，修复授权后崩溃（真机验证）。
- 显示：HTML 面板完整渲染；旧迁移消息的思考块移到正文前并剥离 `<cot>`（真机验证）。
- 启动：冷启动与角色切换默认打开当前角色有消息的最新会话（真机验证）。
- 会话打开：1.0.20 首次进入改为 10 次滚底校正（150ms / 350ms），并保留最后节点变化后的 250ms / 900ms 跟随；冷启动、Intent 指定会话、切换角色均已在真机验证贴底。
- 加载态：1.0.20 增加会话初始化状态、标题“正在加载聊天记录…”和居中加载圈；已有配置的会话先出数据库内容，不再等设置读盘（真机验证）。
- 启动 Intent：1.0.20 修复启动校正使用占位 `assistantId`、以及覆盖 `conversationId` Intent 的问题（真机验证）。
- 权限气泡：设置页 API 警告下方显示，点击可打开系统授权页（真机验证）。
- 品牌：用户可见字符串中的 RikkaHub 已替换为 LuzzyRi；快速入门页已在 `1.0.29` 真机复核，搜索说明显示 Anysearch。
- 默认角色：两个强制性内置助手已删除，归一化会清理旧 ID；空角色列表返回不落盘的临时助手，静态路径不会因空列表崩溃。
- 输入法：点击输入框不再主动显示键盘或弹出输入法选择器，交给系统默认输入法处理。
- 配置导入：通用 RikkaHub 导入的新角色卡会启用 RP 工具、全部预设并关闭全局记忆，同时清空 Skill/快捷消息绑定，只保留自己的世界书绑定。

剩余未验证与边界：

- 供应商互通（第 13 项）已实现并真机验证 Key、URL、预设列表、供应商新增/删除的双向同步；单端不可用时内置列表保留。LuzzyRi 导出的是完整 `ProviderSetting` JSON，包含模型上下文档位、输入/输出模态与类型等字段；RP-Hub 只编辑它现有的名称、URL、Key 与模型 ID，回写补丁更新已有供应商时会保留 LuzzyRi 的高级字段。RP-Hub 新建的供应商只能得到 LuzzyRi 的默认高级配置，因为 RP-Hub UI 没有这些字段的编辑入口。
- 记忆压缩预测已按当前会话正文与总结计算；本轮动态测试已真实生成 7 条逐轮总结并补向量，但全量补录在完成前被手动停止，未验证完整队列跑完。
- Luzzy 预设已增加与 RP-hub 预设不同内容的断言；未逐段人工比对，当前内容为独立提炼，未复制原文。

其他已知限制：

- HTML 面板 WebView 的普惠体渲染未逐屏验证，标记 `NOT_RUN`。
- 单条记忆重试按钮的定向调用未单独验证；本轮触发的是全量补录，已确认真实总结与 embedding 能写入数据库。
- RikkaHub 的 `ProviderSetting` 没有图标字段：RP-Hub 供应商只能按 `apiUrl` / `icon` 提示映射成 Claude、Google 或 OpenAI 类型，无法保留任意原始图标资源。
- 当前桌面没有 LuzzyRi 或 LuzzyRP 的 APK；最终测试包只保留在 `app/build/outputs/apk/github/debug/`。除非用户再次明确要求，桌面不放副本。

## 上游同步

1. 先确认 `documents/rikkahub` 仍是 `c08d720` 的干净克隆；不要在克隆里开发。
2. 在根工程添加上游远端并拉取：

       git remote add upstream https://github.com/rikkahub/rikkahub.git
       git fetch upstream
       git merge upstream/master

3. 优先使用上游实现；只在 LuzzyRP 定制点保留差异。新增代码尽量放进独立文件，减少对上游文件的改动。
4. 同步后重新执行 Anysearch、Milian 导入、RP-Hub 预设、HTML 切分和记忆系统的测试；不要只看编译通过。

## 验证清单

1. `.\gradlew.bat :app:assembleGithubDebug --no-daemon` 退出码为 0；快速检查可先运行 `.\gradlew.bat :app:compileGithubDebugKotlin --no-daemon`。
2. 运行相关 JVM 测试：

       .\gradlew.bat :app:testGithubDebugUnitTest --tests "me.rerere.rikkahub.ui.components.richtext.RichHtmlSplitTest" --tests "me.rerere.rikkahub.ui.components.richtext.MemoryCitationTest" --tests "me.rerere.rikkahub.ui.components.richtext.BracketHighlightTest" --tests "me.rerere.rikkahub.ui.components.message.ChatMessageCardImageTest" --tests "me.rerere.rikkahub.ui.pages.assistant.detail.MilianCardImportTest" --tests "me.rerere.rikkahub.data.model.LuzzyRpPresetsTest" --tests "me.rerere.rikkahub.data.model.AssistantDefaultsTest" --tests "me.rerere.rikkahub.data.ai.ToolChoiceStrategyTest" --tests "me.rerere.rikkahub.data.datastore.DefaultAssistantsTest" --tests "me.rerere.rikkahub.data.datastore.SettingsFieldsTest" --tests "me.rerere.rikkahub.data.sync.importer.RikkaHubMigrationTest" --tests "me.rerere.rikkahub.data.sync.importer.RpHubSnapshotReaderTest" --tests "me.rerere.rikkahub.data.sync.importer.LocalImportSourceTest" --tests "me.rerere.rikkahub.data.sync.importer.LuzzyConfigExtractTest" --tests "me.rerere.rikkahub.data.sync.exporter.RpHubSnapshotWriterTest" --no-daemon

3. 检查 APK 元数据：包名 `com.luzzymeow.luzzyrp.rikkahub.debug`，versionName `1.0.38` / versionCode `39`，minSdk 26，targetSdk 37，compileSdk 37.2。
4. 运行记忆测试：

       .\gradlew.bat :app:testGithubDebugUnitTest --tests "me.rerere.rikkahub.data.model.RpMemoryTest" --no-daemon

5. 在用户同意安装测试且已授权手机在线时：安装 debug APK，验证首页、侧边栏用户设置弹窗、搜索设置、Milian 导入、世界书绑定、配置迁移和记忆设置页。配置迁移至少确认：LuzzyRP 与 LuzzyRi 直读条目出现、导入后角色只绑定自己的世界书、先 RikkaHub 后 LuzzyRP 不互相覆盖、重复导入会刷新设定/世界书但不覆盖聊天与记忆。记忆页至少确认默认启用/增强模式、模型选择、补录按钮、统计与时间线；没有真实模型调用证据时，总结与 embedding 请求标记 `NOT_RUN`。
6. 两端 APK 的 `versionName` 每次重建都要递增小版本号；LuzzyRP 的前三段固定跟随上游 `2.0.6`，LuzzyRi 使用独立的 `1.0.x` 线；桌面显示名分别为 `LuzzyRi`、`LuzzyRP`；安装包文件名形如 `LuzzyRi-1.0.38-debug.apk`、`LuzzyRP-2.0.6.7-debug.apk`。RP-Hub 的 debug 构建不要设置 `versionNameSuffix`。当前用户要求桌面不放 APK，未再次明确要求时不得复制。
7. 不要把“编译通过”写成“设备已验证”；未执行的设备/运行时检查必须标记 `NOT_RUN`。
