# LuzzyRP 开发说明

> LuzzyRP 是基于 RP-Hub 2.0.7 的 Android WebView 封装。当前版本为 `2.0.7.1 / 32`，applicationId 为 `com.luzzymeow.luzzyrp`（debug 后缀 `.debug`）。

## 版本与工程信息

- 上游基线：RP-Hub `2.0.7`
- 当前版本：`2.0.7.1` / versionCode `32`
- SDK：minSdk `26`，compileSdk / targetSdk `37`
- 工具链：Kotlin、AGP `9.2.1`、Gradle `9.4.1`、JDK `21`
- 发布形态：仅 debug APK

## 目录结构

```text
/
├── app/                              # Android WebView 外壳与内置 RP-Hub 前端
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/rphub/             # RP-Hub 2.0.7 前端与 LuzzyRP 定制
│       ├── java/com/luzzymeow/luzzyrp/
│       └── res/
├── docs/
│   ├── 00_INDEX.md
│   ├── rp-hub-development.md
│   ├── releases/                     # 各版本 Release 图文文案
│   └── readme/                       # README 视觉素材
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
├── README.md
└── AGENTS.md
```

## 壳层模块

- `MainActivity.kt`：单 Activity 宿主，创建 WebView，注册 Anysearch / 导出 JS 桥，处理返回键、系统栏 insets 与文件选择结果。
- `AssetExtractor.kt`：把 `assets/rphub` 解压到应用私有目录 `files/rphub`，按 `BuildConfig.ASSET_SIGNATURE` 判断是否需要重新解压。
- `WebViewSetup.kt`：启用 JavaScript、DOM Storage、文件访问与媒体播放，设置 UA 后缀。
- `DownloadHandler.kt`：接管常规 `http(s)` 下载并写入 `Download/LuzzyRP`；`blob:` 导出由前端桥处理。
- `FileChooserHandler.kt`：通过 SAF 处理文件选择，并把 JS console 转发到 Logcat（tag `JSConsole`）。
- `AnysearchBridge.kt`：受限原生桥，只接受来自 `file://` 页面的 `search` / `extract` 请求，访问 Anysearch v1 接口，超时 30s / 60s。
- `ExportBridge.kt`：接收文件名、MIME 与 Base64 内容，写入 `Download/LuzzyRP`。Android 10+ 走 MediaStore Downloads，API 26–28 走公共下载目录或应用外部目录；单文件上限 128 MiB，写入后校验大小。

## 前端资源与定制

`app/src/main/assets/rphub` 以 RP-Hub `2.0.7` 为基线，保留以下 LuzzyRP 定制：

- `vendor/`：本地引入 marked、DOMPurify、Sortable、localforage 与 daisyUI，避免运行时依赖 jsDelivr；角色卡工坊与小说页通过相对路径引用本地库。
- `assets/fonts/`：本地阿里巴巴普惠体 3.0（Regular / Medium / Bold），`theme.css` 将其设为默认 UI 字体。
- **Anysearch 联网搜索**：`built-in-content.js`、`ui-components.js`、`index.html` 与 `app.js` 将 Tavily 替换为 Anysearch；API Key 可留空使用匿名额度，也可通过 `LuzzyAnysearchNative` 原生桥转发。
- **导出落盘**：`core-utils.js` 的 `downloadBlob` 在 Android 上必须调用 `LuzzyExportNative.saveBase64`，成功后返回保存路径或显示名；角色卡 JSON、PNG 与全部分支聊天记录写入 `Download/LuzzyRP`。
- **默认工具状态**：`built-in-content.js` 的默认工具版本为 `2`，关键词检索、Anysearch 联网搜索与随机生成默认启用；`app.js` 负责旧版全关闭配置的一次性迁移。
- **子页面非阻塞字体**：`character/index.html` 与 `novel/index.html` 不再在 `<head>` 中放置阻塞或 `media="print"` 的 Google Fonts 样式表，而是在 `load` 事件后经 `requestIdleCallback`（不支持时退回 `setTimeout`）动态插入，避免外部字体超时拖延 `iframe load` 与加载遮罩；不要改回阻塞式 `<link>`。

上游 `2.0.7` 的 IndexedDB 分页读写与文本缓存、云端备份并发分片与事务恢复、生图画风边界调整，以及手机端菜单/弹窗/角色卡工坊/小说页修复均保持原样；仅上述定制层做移植适配。

## 开发约定

- `app/src/main/assets/rphub` 视作上游树加一层 LuzzyRP 定制；升级上游时整棵替换，再补回 `vendor/`、`assets/fonts/`、Anysearch 与导出桥相关改动，不恢复已删除的旧桥或旧工具脚本。
- `LuzzyAnysearchNative` 与 `LuzzyExportNative` 是仅有的两个原生 JS 桥，不要新增通用文件或网络桥。
- 不要退回“提示导出成功但没有实际文件”的行为；`core-utils.js` 的 `downloadBlob` 必须保留原生桥路径与失败提示。
- 默认字体由 `theme.css` 的 `@font-face` 与 `--font-sans` 控制；不要删除字体文件或改回系统字体。`novel/index.html` 的正文衬线排版沿用 `Noto Serif SC`，与默认 UI 字体分开。
- `replaceUserNamePlaceholder` 只影响渲染，不改写存储中的开场白与聊天记录；用户名变化时清理渲染缓存。
- `built-in-content.js` 中的 `<nsfw_rules>` 规则段不可修改。
- `AssetExtractor` 只解压 `assets/rphub`；若新增资源根目录，需同步修改 `AssetExtractor.kt` 与 `app/build.gradle.kts` 的签名计算。
- WebView 远程调试只在 debug 构建开启；JS 语法可用 `node --check` 校验。
- 工程没有单元测试源码，`:app:assembleDebug` 成功与设备验证是最低验收门槛。

## 构建环境与本机命令

本机参考环境：

- JDK 21：`D:\.Luzzy\Tool\Java\jdk-21`
- Android SDK：`D:\.Luzzy\Tool\Android\Sdk`（platforms `android-37.0`）
- Gradle 用户目录：`D:\.Luzzy\Tool\Gradle`

PowerShell：

```powershell
cd D:\.Luzzy\LuzzyRP
$env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
$env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
.\gradlew.bat :app:assembleDebug --no-daemon
```

产物：

```text
app\build\outputs\apk\debug\app-debug.apk
```

## 构建与发布规则

- 仅发布 debug APK；除非用户明确要求，不执行 `assembleRelease`。
- 每次重新构建并交付 APK，递增 `versionCode` 与 `versionName` 最后一位，并同步版本表、README 与验证记录。
- 未经用户确认的测试包不要放桌面；桌面只保留用户明确确认的最终交付包。
- Release 只附加 debug APK，文件名为 `LuzzyRP-<version>-debug.apk`。
- 发布后核对 Release 资产状态、版本号、大小与 SHA-256。
- 不提交 APK、`build/`、`.gradle/`、`.kotlin/`、`local.properties`、`keystore.properties`、`.env` 或本地密钥。

## 设备验证

- 视觉与运行时验收统一使用本机 Android 模拟器 `medium_phone`（Android 35 x86_64，1080×2400 @420dpi，ADB 序列 `emulator-5554`）。入口为 `D:\.Luzzy\Tool\Android\Sdk\emulator\emulator.exe`；执行前先用 `adb devices -l` 确认状态为 `device`。
- 不再使用手机 ADB 作为默认验收设备；确需真机时必须重新取得用户明确授权。
- 禁止对 Pico/VR 设备执行任何 ADB 命令。
- 覆盖安装使用 `adb install -r`，默认保留应用数据；模拟器未启动或不可用时设备验证标记 `NOT_RUN`。
- “编译通过”不等于“设备已验证”；未执行的界面与交互必须标记 `NOT_RUN`。

## 验证清单

1. `:app:assembleDebug` 成功且退出码为 0。
2. 检查 APK 元数据：applicationId `com.luzzymeow.luzzyrp.debug`，versionName `2.0.7.1`，versionCode `32`，minSdk `26`，targetSdk `37`。
3. 在模拟器安装并启动，确认 WebView 加载首页、返回键、文件选择与系统栏适配正常；角色卡工坊与小说页应在合理时间内退出加载遮罩。
4. 验证角色卡 JSON、PNG 与全部分支聊天记录真实写入 `Download/LuzzyRP/`；未执行时标记 `NOT_RUN`。
5. 对 `app/src/main/assets/rphub` 下全部 JS 运行 `node --check`，确认前端脚本语法正常。
6. 对照上游 RP-Hub 2.0.7，确认新增文件仅限 `vendor/`、`assets/fonts/`、`assets/images/sta1n.png` 与计划保留的定制改动。

## 本次验证记录（2026-12-22）

- `:app:assembleDebug` 构建成功（36 tasks，exit 0），APK 大小 21,218,148 bytes，SHA-256 `C31BED8672E36A6F7CD768CBE516B7A0F4A78A0D6DE7621989EA22D4FEC99DBF`。
- `aapt2 dump badging` 确认包名 `com.luzzymeow.luzzyrp.debug`、versionName `2.0.7.1`、versionCode `32`、minSdk `26`、targetSdk `37`。
- `apksigner` 确认 V2 签名证书 SHA-256 与 `v2.0.6.8` 一致（`81407602512c9087a85962ba400b581255e8168abdeaf485f711fc0104dd10a1`），可直接覆盖安装。
- `node --check` 校验 `app/src/main/assets/rphub` 下全部 JS 通过。
- Android 35 x86_64 `medium_phone` 模拟器实测通过：启动与 2.0.7 公告、首页、保存用户、角色卡管理、新建角色卡、强制停止重开后的数据持久化、对话页、主导航、添加角色卡、设置页与高级设置页；截图保存在 `docs/readme/`。
- 修复子页面字体阻塞后复测：角色卡工坊与小说页均在 2 秒内退出加载遮罩，`localforage` 与 Vue 正常加载，正文渲染无报错；在独立 AVD 的最终 APK 上再次复测角色卡工坊与小说页通过。
- 通过 WebView 调试接口实测 `RPHubCardUtils.downloadBlob` / `LuzzyExportNative.saveBase64`：写入 `Download/LuzzyRP/luzzyrp-final-smoke.txt`，内容与大小一致（测试文件已清理）。
- 通过角色卡工坊 UI 实测 JSON 导出：生成 `Download/LuzzyRP/character.json`（241 bytes），导出成功后弹窗正常关闭（测试文件已清理）。
- 通过 WebView 调试接口实测 `LuzzyAnysearchNative.request('search', ...)`：匿名额度返回 HTTP 200 与结果数据（测试输出已清理）。
- 角色卡 PNG 与全部分支聊天 `.jsonl` 的端到端 UI 导出、真实模型聊天、云备份上传/下载、真实生图与旧版 WebView 兼容性未在本次验证中执行（`NOT_RUN`）。

## 已知限制

- 主界面与子页面仍依赖 CDN 加载 Vue 3、Tailwind CSS；默认 UI 字体与 marked、DOMPurify、Sortable、localforage、daisyUI 已本地打包，外部字体为异步加载。
- 模拟器验收结果需在交付记录中单独标注，不能以编译成功替代。
