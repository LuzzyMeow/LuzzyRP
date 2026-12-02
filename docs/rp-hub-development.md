# RP-Hub 开发补充说明

> 本文件是从旧 `rp-hub` 分支迁移的详细技术补充。仓库唯一分支规则以根 `AGENTS.md` 为准；当前 RP-Hub `2.0.6.7 / 30` 位于仓库根目录。

## 分支与版本

仓库永远只有一个长期分支 `main`，两个应用在同一个提交里维护，都**只发布 debug APK**，不执行 `assembleRelease` 或任何 release/AAB 发布。

- 仓库根目录：RP-Hub `2.0.6.7 / 30` WebView 壳，applicationId `com.luzzymeow.luzzyrp`。
- `rikkahub/` 子目录：基于 RikkaHub `c08d720` 的 LuzzyRi 二创版，applicationId `com.luzzymeow.luzzyrp.rikkahub`，versionName `1.0.38`，versionCode `39`。

版本号规则：LuzzyRP 的 versionName 前三位与上游 RP-Hub 保持一致，只有第四位由我们递增（上游 `2.0.6`，最近内部构建 `2.0.6.6`，本次对外发布 `2.0.6.7`）；LuzzyRi 使用独立的 `1.0.x` 版本线，从 `1.0.0` 开始。

根目录 `documents/` 保存 LuzzyRi 上游参考与角色卡测试资料：

- `documents/rikkahub/`：RikkaHub 在 `c08d720036857445038249220a9168009e3160a0` 的只读克隆，被 `.gitignore` 忽略；恢复命令见 `documents/README.md`。
- `documents/Milian.png`：酒馆 v3 角色卡回归样本（`ccv3`、头像、一本含两项条目的世界书）。

## 项目定位

LuzzyRP 是 RP-Hub 的 Android WebView 封装。Kotlin 壳负责启动 WebView、解压静态资源、文件选择/下载和系统栏适配；业务界面全部来自 app/src/main/assets/rphub 中的 RP-Hub 2.0.6 前端。

- applicationId: com.luzzymeow.luzzyrp
- versionCode: 29
- versionName: 2.0.6.7
- compileSdk / targetSdk: 37
- minSdk: 26
- Kotlin，AGP 9.2.1，Gradle 9.4.1，JDK 21

## 目录结构

- app/src/main/java/com/luzzymeow/luzzyrp/MainActivity.kt：单 Activity 宿主；创建 WebView、绑定下载与文件选择、处理返回键和系统栏 insets。
- app/src/main/java/com/luzzymeow/luzzyrp/util/AssetExtractor.kt：把 assets/rphub 解压到应用私有目录，使用 BuildConfig.ASSET_SIGNATURE 判断是否需要重新解压。
- app/src/main/java/com/luzzymeow/luzzyrp/web/WebViewSetup.kt：WebView 设置（JavaScript、DOM Storage、本地文件访问、UA 后缀 LuzzyRP/2.0.6.7）。
- app/src/main/java/com/luzzymeow/luzzyrp/web/DownloadHandler.kt：下载处理。
- app/src/main/java/com/luzzymeow/luzzyrp/web/FileChooserHandler.kt：文件选择器与 JS console 转发（Logcat tag: JSConsole）。
- app/src/main/java/com/luzzymeow/luzzyrp/web/AnysearchBridge.kt：Anysearch 受限原生桥，只允许搜索与网页提取。
- app/src/main/java/com/luzzymeow/luzzyrp/web/ExportBridge.kt：角色卡/聊天/预设等 blob 导出的受限原生落盘桥；只接受文件名、MIME 和 Base64 内容，写入 Downloads/LuzzyRP。
- app/src/main/java/com/luzzymeow/luzzyrp/web/MigrationSnapshotBridge.kt：把 RP-Hub 的完整数据写入应用外部目录 `Android/data/com.luzzymeow.luzzyrp[.debug]/files/LuzzyRP/luzzyrp_snapshot.json`，供 LuzzyRi 扫描导入。
- app/src/main/java/com/luzzymeow/luzzyrp/web/MigrationSnapshotProvider.kt：只读 ContentProvider，authority 为 `${applicationId}.migration`，只暴露上述快照文件；调用方必须是 `com.luzzymeow.luzzyrp.rikkahub` 或其 `.debug`，不要扩展成通用文件接口。
- app/src/main/assets/rphub/assets/js/migration-snapshot.js：快照组装与去抖写入；由 `app.js` 注册数据提供者，在角色/世界书/聊天/记忆/供应商变化后 2.5 秒刷新，启动后也会刷新一次。
- app/src/main/java/com/luzzymeow/luzzyrp/web/LuzzyRiSnapshotBridge.kt：只读读取 LuzzyRi 的 `content://com.luzzymeow.luzzyrp.rikkahub[.debug].migration/snapshot`，供“从 LuzzyRi 直接导入”使用。
- app/src/main/assets/rphub/assets/js/luzzyri-import.js：把 LuzzyRi 快照转换为 RP-Hub 角色卡、世界书、分支聊天与记忆；按 `sourceId` 记录已导入角色，重复导入只更新设定与世界书，不覆盖本地聊天。
- app/src/main/java/com/luzzymeow/luzzyrp/web/ProviderSyncBridge.kt：通过 ContentResolver 调用 LuzzyRi 的 `get_providers` / `set_providers`，只访问 LuzzyRi 的 `.migration` authority。
- app.js 的供应商同步块：每 2.5 秒读取 LuzzyRi 供应商；匹配 baseUrl 的更新 Key/URL，未匹配的追加 `luzzy:<id>`；首次就绪与读取签名变化时回写 `providers`/`deleted` 补丁。RP-Hub 的 `apiProviderOptions` 是预设列表，必须全量回写，包括空 Key；LuzzyRi 删除预设供应商后会按预设重新补齐。
- Key 清空：RP-Hub 清空 Key 会写入 LuzzyRi；LuzzyRi 清空 Key 后，RP-Hub 在 8 秒推送保护窗口之外的下一次轮询清空本地 Key，避免刚推送尚未落盘的 Key 被误判为远端清空。
- 同步降级：读取失败、LuzzyRi 未安装或桥不可用时，`ProviderSyncBridge.readProviders` 返回空字符串，`app.js` 直接跳过合并与回写；不能清空内置供应商、Key 或模型，RP-Hub 必须能脱离 LuzzyRi 独立使用。

快照提供者在 `app.js` 里必须先把 `Promise.all` 的结果赋给新变量（当前为 `snapshotCharacters`）。直接写 `const characters = await Promise.all(characters.value.map(...))` 会触发 TDZ，快照会静默地从不生成。
- app/src/main/assets/rphub：上游 RP-Hub 2.0.6 静态资源（26 个上游文件 + vendor 下 3 个运行时库）；这是应用界面和业务逻辑的唯一来源。
- app/src/main/assets/rphub/assets/fonts：本地阿里巴巴普惠体 3.0 字体文件，作为全局字体兜底。
- app/src/main/res/mipmap-*：应用图标（普通、圆形、自适应前景）；自适应图标背景色为 #FDEFDC。
- gradle/libs.versions.toml：依赖版本统一入口。
- local.properties：本机 SDK 路径，已被 .gitignore 忽略，不要提交。

## 构建环境（本机参考）

- JDK 21：D:\.Luzzy\Tool\Java\jdk-21
- Android SDK：D:\.Luzzy\Tool\Android\Sdk
  - platform-tools 37.0.3
  - build-tools 36.0.0 / 37.0.0
  - platforms/android-37.0
  - cmdline-tools latest 23.0.0
- Gradle 用户目录：D:\.Luzzy\Tool\Gradle
- 用户级环境变量已设置 JAVA_HOME、ANDROID_HOME、ANDROID_SDK_ROOT、GRADLE_USER_HOME；已打开的终端需要重启才会继承。

如果环境变量不存在，显式指定：

    cd D:\.Luzzy\LuzzyRP
    JAVA_HOME='D:/.Luzzy/Tool/Java/jdk-21' GRADLE_USER_HOME='D:/.Luzzy/Tool/Gradle' ./gradlew :app:assembleDebug --no-daemon

PowerShell：

    cd D:\.Luzzy\LuzzyRP
    $env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
    $env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
    .\gradlew.bat :app:assembleDebug --no-daemon

## 构建规则

默认只构建 debug：

    ./gradlew :app:assembleDebug --no-daemon

产物：

    app/build/outputs/apk/debug/app-debug.apk

- 默认只在 `app/build/outputs/apk/debug/` 保留产物。只有用户明确确认这是最终交付版本后，才把副本放到桌面：`C:\Users\Administrator\Desktop\LuzzyRP-<versionName>-debug.apk`；未经确认的测试包不要放桌面。
- versionName 的第四位是本项目自己的发布序号；前三位只在同步上游基线时随上游更新，不能自行改动。
- 每次重新构建并交付 APK 时，必须递增 versionCode 与 versionName 的最后一段小版本号（如 `2.0.6.6` → `2.0.6.7` / `26` → `27`），并同步更新桌面文件名与本文件的版本信息。
- 只发布 debug APK；除非用户明确要求，不要执行 assembleRelease。
- release 构建需要根目录 keystore.properties，并且需要用户提供签名信息；没有 keystore 时 release signingConfig 不创建，debug 仍可正常构建。
- 构建产物、.gradle、local.properties、keystore.properties 都不要提交。

## 设备验证

- 只使用用户明确授权的手机 ADB；当前授权设备为小米 `25098PN5AC`（序列号 `df97f3c4`）。执行前先用 `adb devices -l` 确认状态为 `device`。
- 禁止对 Pico/VR 设备执行任何 ADB 命令（包括当前在线的 `PA921BMGL3190210G`）；没有授权手机连接时设备验证标记 `NOT_RUN`。
- 覆盖安装使用 `adb install -r`，默认保留应用数据。

## 开发约定

- app/src/main/assets/rphub 视为上游原始树；仅 vendor/ 下保留 marked、DOMPurify、Sortable 三个本地运行时库，避免设备无法访问 jsDelivr。升级上游时整棵目录替换为官方 release 的最新版本，再补回 vendor/ 与 assets/fonts/，不要恢复已删除的 assets/ext、旧 LuzzyBridge 或旧工具脚本。`AnysearchBridge` 与 `ExportBridge` 是仅允许保留的两个受限原生 JS 桥。
- RP-Hub 的导出在浏览器走 `blob:` URL，WebView 的 DownloadListener 无法消费。`core-utils.js` 的 `downloadBlob` 必须先走 `LuzzyExportNative.saveBase64`，保存成功后再提示成功；不要退回“只显示成功但没有实际文件”的行为。Android 10+ 写入 MediaStore Downloads/LuzzyRP；API 26–28 优先公共 Downloads/LuzzyRP，无权限时写应用外部 Downloads/LuzzyRP 并在结果中返回路径。
- 升级 upstream 后同步修改 app/build.gradle.kts 的 versionCode/versionName、WebViewSetup.kt 的 UA 后缀（当前 `LuzzyRP/2.0.6.7`），并重新构建 debug。
- 快照只读取 RP-Hub 已持久化的角色卡、分支聊天、逐轮记忆、世界书与供应商；不要为了“实时”去解析 WebView 的 IndexedDB，也不要让快照桥接受任意路径。
- 工具调用策略的“强制”由两处共同实现，改动时不要只改其中一处：`api-utils.js` 在首轮请求体写入 `tool_choice: 'required'`（`requireTool`），`built-in-content.js` 的 `buildActiveToolSystemPrompt` 与最新用户消息尾注 `reminders.force` 负责提示模型先调用工具。续写轮 `activeToolDepth > 0` 会恢复 `auto`，避免死循环。
- 默认字体是阿里巴巴普惠体 3.0：`assets/css/theme.css` 用 `@font-face` 加载 `assets/fonts/AlibabaPuHuiTi-3-{55,65,85}-*.woff2`，`--font-sans` 首选该字体，`body` 使用 `--font-sans`。不要删掉字体文件或把 `--font-sans` 改回系统字体；novel 阅读页的 `--font-main: 'Noto Serif SC'` 是刻意的正文衬线排版，不属于默认 UI 字体。
- 消息渲染时 `replaceUserNamePlaceholder` 把 `{{user}}` 替换为当前用户昵称，渲染缓存会在用户名变化时清理；开场白与聊天记录里保留原文，不应在存储层改写。
- built-in-content.js 中的 <nsfw_rules> 规则段不可修改。
- AssetExtractor 只解压 assets/rphub；新增资源根目录时必须同步修改 AssetExtractor.kt 和 app/build.gradle.kts 的签名计算。
- WebView 远程调试只在 debug 构建开启。
- 没有测试源码；当前以 assembleDebug 成功作为最低验证门槛。不要声称运行了不存在的测试。

## 验证清单

1. 构建成功且退出码为 0。
2. 检查 APK 元数据：包名 com.luzzymeow.luzzyrp.debug，versionName 2.0.6.7-debug，compileSdk 37，minSdk 26，targetSdk 37。
3. 在用户同意安装测试且已授权手机在线时：adb install -r app/build/outputs/apk/debug/app-debug.apk，启动后确认 WebView 能加载首页、返回键和文件选择可用。
4. 检查 app/src/main/assets/rphub 的 26 个上游文件与上游 release 逐文件一致（vendor/ 下 3 个本地运行时库除外，升级场景）。
5. 导出验证：角色卡 JSON/PNG/聊天记录导出后，Downloads/LuzzyRP 下必须出现实际文件；未连接设备时标记 `NOT_RUN`，不要只凭 toast 判断成功。
6. 迁移验证：启动 RP-Hub 后，应用外部目录下应出现 `LuzzyRP/luzzyrp_snapshot.json`；`adb shell content query --uri content://com.luzzymeow.luzzyrp.debug.migration/snapshot` 应返回一行。LuzzyRi 端“配置迁移 → LuzzyRP”应能直接导入，不需要手动导出。设备未连接时标记 `NOT_RUN`。
7. 反向迁移验证：先打开一次 LuzzyRi 生成 `LuzzyRi/luzzyri_snapshot.json`，再在 RP-Hub 设置 → 高级设置 → 备份与转移点击“从 LuzzyRi 直接导入”，应导入角色、世界书、分支聊天与记忆。手机未连接或未授权 ADB 时标记 `NOT_RUN`。
8. 供应商互通验证：RP-Hub 修改 API Key 后 LuzzyRi 的设置应更新；LuzzyRi 修改 Key 后 RP-Hub 2.5 秒内显示新掩码；LuzzyRi 新增供应商应出现在 RP-Hub 列表，删除后从列表移除；将 `LuzzyProviderSyncNative.readProviders` 临时置空时，内置供应商仍保留。

## 构建与验证记录（2026-11-30 — 2026-12-01）

> 下列 `2.0.7.x` 是 2026-12-02 之前使用的内部编号，未对外发布。按“前三段跟随上游 `2.0.6`”的规则，对外版本统一为 `2.0.6.7 / 30`。

- `2.0.7.0 / 27` 构建成功。源码新增：读取签名变化时全量回写预设供应商；LuzzyRi 清空 Key 的反向传播（8 秒推送保护窗口）；LuzzyRi 不存在时 `readProviders` 返回空字符串并跳过同步；移除 `luzzy:` 供应商时清理本地 Key 与选中状态。
- `2.0.6.7 / 30` 构建成功；用于与 LuzzyRi `1.0.38 / 39` 一起发布。
- `2.0.7.1 / 28` 真机验证供应商新增/删除双向同步：LuzzyRi 新增 OpenAI 供应商 `SyncProbe` 后，RP-Hub 列表出现该项；LuzzyRi 删除后，RP-Hub 轮询同步移除，两端均无残留。
- `node --check app/src/main/assets/rphub/assets/js/app.js` 通过。
- `2.0.7.1 / 28` 真机验证单端降级：在 RP-Hub 供应商菜单已打开时临时禁用 LuzzyRi，6 秒后列表仍保留 STA1N API、DeepSeek、OpenRouter、SiliconFlow 与自定义入口；随后已立即恢复 LuzzyRi。供应商增删同样已完成双向真机验证。

## Release v2.0.6.7

- GitHub Release：`https://github.com/LuzzyMeow/LuzzyRP/releases/tag/v2.0.6.7`
- 同时发布 `LuzzyRP-2.0.6.7-debug.apk` 与 `LuzzyRi-1.0.38-debug.apk`，均为 debug 包。
- 授权手机 `df97f3c4` 覆盖安装后为 `2.0.6.7 / 30`，`files/rphub` 与既有角色/聊天数据保留。

## 设备验证记录（2026-11-30）

已授权手机 `25098PN5AC`（ADB 序列号 `df97f3c4`）上的结果：

- 修复 TDZ 后快照真实生成，`luzzyrp_snapshot.json` 约 12.9 MB；LuzzyRi 端能直接读取该快照并完成导入。
- 角色卡导出通过 WebView 调试直接调用 `RPHubCardUtils.downloadBlob`，两次均返回 `ok:true`，文件真实出现在 `/sdcard/Download/LuzzyRP/`（`luzzy-export-probe.txt` 18 B、`luzzy-png-probe.png` 4 B）。
- 默认字体确认为阿里巴巴普惠体 3.0（主界面与消息正文均按 `--font-sans` 渲染）。
- `2.0.7.1` 真机从角色卡管理的完整 UI 菜单逐项导出：`许星河总想抱我而洛末残总在叹气.json`（26,170 B，`data.name` 与 `data.character_book` 均存在）、同名 `.png`（2,292,360 B，PNG 签名有效）、同名 `_全部分支_chat.jsonl`（3,839 B，首行 `type=rp-hub-branch-chat`、1 个分支），均落在 `/sdcard/Download/LuzzyRP/`。

## 已知限制与待汇总

- 用户反馈的 LuzzyRi `1.0.10` 问题尚未汇总；收到后在这里登记并同步修复对应分支。
