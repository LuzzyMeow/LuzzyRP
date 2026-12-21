<h1 align="center">LuzzyRP</h1>

<p align="center">
  <img src="docs/readme/banner.png" alt="LuzzyRP" width="100%"><br>
  <strong>Android 上的 RP-Hub 角色扮演工作台</strong><br>
  把角色卡、世界书、记忆与联网搜索装进一个 WebView 应用。
</p>

<p align="center">
  <img src="https://img.shields.io/badge/version-2.0.7.1-566b76?style=for-the-badge" alt="版本 2.0.7.1">
  <img src="https://img.shields.io/badge/build-32-788d85?style=for-the-badge" alt="构建 32">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0 及以上">
  <img src="https://img.shields.io/badge/RP--Hub-2.0.7-6f8d82?style=for-the-badge" alt="RP-Hub 2.0.7">
  <img src="https://img.shields.io/badge/license-CC%20BY--NC%204.0%20%2F%20AGPL--3.0-477e9b?style=for-the-badge" alt="许可">
</p>

<p align="center">
  <a href="#功能一览">功能一览</a> ·
  <a href="#角色卡与对话">角色卡与对话</a> ·
  <a href="#记忆联网与工具">记忆与工具</a> ·
  <a href="#界面预览">界面预览</a> ·
  <a href="#下载">下载</a> ·
  <a href="docs/releases/luzzyrp-2.0.7.1.md">发布说明</a> ·
  <a href="#从源码构建">从源码构建</a> ·
  <a href="docs/rp-hub-development.md">开发文档</a>
</p>

---

## LuzzyRP 2.0.7.1 · 长对话更快，备份更稳

LuzzyRP 将 **RP-Hub 2.0.7** 的完整网页前端打包进 Android APK，界面与业务逻辑由 RP-Hub 负责；Kotlin 壳负责启动 WebView、解压资源、系统文件选择、下载导出、系统栏适配与两座受限原生桥。

**2.0.7.1（构建 32）** 全量同步 RP-Hub 2.0.7：长对话、记忆、消息检索与批量补录显著提速，云端备份采用并发分片传输与事务恢复，手机端菜单、弹窗、角色卡工坊与小说页完成一批交互修复。LuzzyRP 保留 Anysearch 联网搜索、原生导出桥、本地阿里巴巴普惠体 3.0 与本地运行时库；角色卡工坊所需的 localforage、daisyUI 也已随 APK 打包，子页面加载不再被外部字体请求阻塞。

### 本版本要点

- **上游 2.0.7 全量同步**：长对话发送前准备、记忆页、聊天记录浏览、消息检索与批量补录取入上游性能优化；云端备份并发传输与事务恢复、新画风只影响新图/手动重画等改动全部合入。
- **角色卡工坊与小说页修复**：标签指示器错位、模型菜单遮挡、小说章节意外展开、正文显示不全及检索后跳回章首等问题随上游修复；子页面字体改为异步加载，页面不再长时间停在加载遮罩。
- **更稳的云端备份**：上传与下载采用自适应并发和分片传输，下载校验大小与 SHA-256；恢复内容先暂存，最后一笔事务提交，失败时整体回滚。
- **Anysearch 与本地导出**：网页搜索和网页正文读取由 Anysearch 提供，API Key 可留空使用匿名额度；`LuzzyExportNative` 接管 `blob:` 导出，角色卡 JSON / PNG 与全部分支聊天记录真实写入 `Download/LuzzyRP/`。
- **本地字体与前端资源**：默认 UI 字体为阿里巴巴普惠体 3.0；marked、DOMPurify、Sortable、localforage、daisyUI 随 APK 打包，不依赖 jsDelivr。
- **Android 体验补齐**：支持 SAF 文件选择器、返回键回退、系统栏 insets、软键盘视口适配与 debug 构建的 WebView 调试。

## 功能一览

| 区域 | 当前能力 |
|---|---|
| **角色与对话** | 导入 JSON / PNG 角色卡与聊天记录；角色卡工坊新建、生成、编辑、导出；世界书、分支聊天、预设、正则、UI 模板、文风过滤与沉浸模式。 |
| **记忆系统** | 基础模式的逐轮总结，增强模式的向量召回（相似度 ≥ 48%，最多 10 条）、二次压缩、补录与向量模型选择；超过保留楼层后用总结替代较早正文，不删除原聊天；分页存储与渲染缓存降低长对话等待。 |
| **模型与生成** | 内置 STA1N API、DeepSeek、OpenRouter、SiliconFlow 与自定义兼容服务；聊天主模型、记忆总结模型、记忆向量模型、变量分析模型；生图密钥、画风、比例与数量设置；新画风只作用于新图与手动重画。 |
| **联网与工具** | Anysearch 联网搜索、网页读取、关键词检索、随机生成；检索优先扫描最近楼层，命中足量匹配后跳过更早记录；工具调用支持自适应与强制；Gemini 抗截断通过 `output_reply` 工具提交正文。 |
| **创作与浏览** | 角色卡生成、角色卡工坊、小说生成与阅读、万相广场；角色卡工坊与小说页完成移动端布局与交互修复。 |
| **本地数据** | 角色卡、世界书、分支聊天、记忆与设置保存在 WebView 本地存储；支持 IndexedDB 分页读写与文本缓存；云端备份支持并发分片、完整性校验与事务恢复。 |
| **导出与文件** | 角色卡 JSON / PNG、全部分支聊天 `.jsonl`、预设、正则、世界书与 UI 模板等通过原生导出桥写入 `Download/LuzzyRP/`。 |
| **外观与适配** | 浅色/深色主题、阿里巴巴普惠体 3.0、对话字体大小滑块与即时预览、移动端键盘与返回键适配、系统栏 insets、SAF 文件选择器。 |
| **数据边界** | 原生 JS 桥只保留 Anysearch 与导出两个入口；导出文件名、MIME 与体积（单文件 ≤ 128 MiB）均由原生层校验。 |

## 角色卡与对话

LuzzyRP 的角色卡与聊天能力来自 RP-Hub 2.0.7：

- **角色卡导入与工坊**：支持酒馆风格 JSON / PNG 角色卡，卡内世界书随角色导入；角色卡工坊支持新建、AI 生成、编辑、导出与一键导入游玩。
- **分支与聊天管理**：同一角色可维护多个剧情分支；可导入 `.jsonl` 分支聊天，可导出全部剧情分支。
- **预设与扩展**：预设、正则脚本、世界书、UI 模板均可配置与导入导出；UI 模板支持在聊天中渲染 HTML 面板与变量分析。
- **阅读体验**：支持 Markdown 渲染、文风过滤、思考过程折叠、消息编辑与重生成、背景与沉浸模式切换。
- **创作页面**：角色卡工坊的标签栏、模型菜单与移动端弹窗已修复；小说生成页修复章节意外展开、正文截断与检索后跳回章首。

所有角色、世界书、分支聊天与设置都保存在当前应用的 WebView 本地存储中；首次安装或清除应用数据后为空。

## 记忆、联网与工具

### 记忆系统

- **基础模式**：总结模型按轮生成记忆，超过“保留最近楼层”后，在请求中以对应总结替代较早的 AI 正文。
- **增强模式**：使用向量模型为“用户原输入 + 对应总结”生成向量；按最新输入召回相似度不低于 48% 的记忆，最多 10 条，按时间顺序附在最新用户消息后，仅作用于当次请求。
- **二次压缩与补录**：最近 25 轮保留逐轮总结，更早历史按每 5 个轮次压缩；补录弹窗显示总结、向量与压缩进度，支持更换向量模型后重新补录。

RP-Hub 2.0.7 优化了长对话与记忆链路。按上游公告，长对话发送前准备时间缩短 97%、打开记忆页缩短 97%、翻看聊天记录缩短 36%、检索最近消息缩短 99%、检索历史消息缩短 67%、批量补录准备缩短 74%。存储层按页读写聊天与列表数据，渲染层复用文本缓存；关键词检索从最近楼层向前扫描，找到足量完全匹配后提前结束。

### Anysearch 联网搜索

联网搜索工具由 Tavily 替换为 **Anysearch**：

- 支持搜索词查询，也支持输入真实 `http(s)` URL 读取网页正文；
- 搜索、读取动作通过 `LuzzyAnysearchNative` 调用 `api.anysearch.com/v1/search` 与 `/v1/extract`，并区分超时、网络错误、额度不足与 HTTP 错误；
- API Key 可留空使用匿名额度，也可以在工具设置中填写自己的 Key 提升额度；
- 关键词检索用于当前对话历史原文，随机生成用于模型指定范围的随机数或候选抽取，均不访问网络。

### 工具调用与兼容

- 工具调用支持“自适应”和“强制”两种模式；模型与接口需支持 `tools` / `tool_choice`。
- 主对话的 Gemini 抗截断通过 `output_reply` 工具提交正文，不会无限续写；只有完全没有正文、思考与工具调用的空响应才自动重试，最多 3 次请求。

## 界面预览

<p align="center">
  <img src="docs/readme/screenshot-chat.png" alt="LuzzyRP 对话界面" width="46%">
  <img src="docs/readme/screenshot-menu.png" alt="LuzzyRP 主导航" width="46%">
</p>

<p align="center"><sub>对话页与主导航（Android 35 x86_64 模拟器实拍，演示数据）</sub></p>

<p align="center">
  <img src="docs/readme/screenshot-add-character.png" alt="LuzzyRP 添加角色卡" width="46%">
  <img src="docs/readme/screenshot-settings.png" alt="LuzzyRP 设置页" width="46%">
</p>

<p align="center"><sub>添加角色卡与 API / 供应商设置</sub></p>

<p align="center">
  <img src="docs/readme/screenshot-workshop.png" alt="LuzzyRP 角色卡工坊" width="46%">
  <img src="docs/readme/screenshot-novel.png" alt="LuzzyRP 小说生成页" width="46%">
</p>

<p align="center"><sub>角色卡工坊与小说生成页（本地运行时库与异步字体加载）</sub></p>

<p align="center">
  <img src="docs/readme/screenshot-settings-advanced.png" alt="LuzzyRP 高级设置、对话字体大小与备份入口" width="46%">
</p>

<p align="center"><sub>高级设置、对话字体大小即时预览与云端备份入口</sub></p>

<p align="center">
  <img src="docs/readme/icon.png" alt="LuzzyRP 应用图标" width="112">
</p>

<p align="center">
  <img src="docs/readme/architecture.svg" alt="LuzzyRP 结构与数据流示意图" width="100%">
</p>

<p align="center"><sub>结构与数据流示意图（非应用界面截图）</sub></p>

## 下载

当前版本 `2.0.7.1`（versionCode `32`）已发布至 [GitHub Releases](https://github.com/LuzzyMeow/LuzzyRP/releases/tag/v2.0.7.1)。下载包名为 `LuzzyRP-2.0.7.1-debug.apk`，大小 21,218,148 bytes，SHA-256 为 `C31BED8672E36A6F7CD768CBE516B7A0F4A78A0D6DE7621989EA22D4FEC99DBF`；图文发布说明见 [docs/releases/luzzyrp-2.0.7.1.md](docs/releases/luzzyrp-2.0.7.1.md)。

目前只发布 debug APK，使用 Android 调试证书签名。升级时直接覆盖安装，聊天、角色卡与设置都会保留；先卸载再安装会清空应用数据。

主界面与子页面仍需联网加载 Vue 3 与 Tailwind CSS；marked、DOMPurify、Sortable、localforage、daisyUI 及默认 UI 字体已随 APK 本地提供，外部字体改为异步加载，不阻塞页面打开。

当前源码（`2.0.7.1 / 32`）已通过 `:app:assembleDebug` 构建，并在 Android 35 x86_64 `medium_phone` 模拟器上验收首页、角色卡创建、强制停止重开后的数据持久化、对话页、主导航、添加角色卡、设置页、角色卡工坊与小说页。Anysearch 原生桥匿名搜索返回 HTTP 200；角色卡工坊 JSON 导出经原生桥真实写入 `Download/LuzzyRP/` 并校验内容（测试文件已清理）。角色卡 PNG 与全部分支聊天 `.jsonl` 的端到端 UI 导出、真实模型聊天、云端备份上传/下载、真实生图与旧版 WebView 兼容性在本次验收中未执行（`NOT_RUN`）。

## 从源码构建

需要 JDK 21 与 Android SDK 37。

```powershell
cd D:\.Luzzy\LuzzyRP
$env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
$env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
.\gradlew.bat :app:assembleDebug --no-daemon
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。机器上若未配置 Android SDK 路径，可在本地 `local.properties` 指定 SDK 目录。

| 目录 | 内容 |
|---|---|
| `app/` | Android WebView 外壳、资源解压、Anysearch / 导出桥与内置 RP-Hub 前端 |
| `app/src/main/assets/rphub/` | RP-Hub 2.0.7 前端、角色卡工坊、小说页、主题/语言资源与 `vendor/` / `assets/fonts/` 本地资源 |
| `docs/` | 文档索引、开发说明、Release 图文与 README 视觉素材 |
| `gradle/` | Gradle Wrapper 与依赖版本目录 |
| `README.md` | 项目总览、版本与下载说明 |

更详细的壳层模块、前端定制、构建与设备验证规则见 [`docs/rp-hub-development.md`](docs/rp-hub-development.md)。

LuzzyRP 与上游的差异集中在 Android 壳层、`vendor/` 本地运行时库、`assets/fonts/`、Anysearch、原生导出桥与子页面异步字体加载；其余前端业务行为保持 RP-Hub 2.0.7 原样。

## 许可与致谢

- `app/src/main/assets/rphub/` 是 [RP-Hub](https://github.com/STA1N156/RP-Hub) 2.0.7 的前端，作者 STA1N156，按 [CC BY-NC 4.0](LICENSE) 授权，**不可商用**。
- LuzzyRP 的 Android 外壳按 [AGPL-3.0](LICENSE-AGPL-3.0) 授权。
- RP-Hub 前端在本仓库中针对 Android WebView 做了打包与定制：本地运行时库、默认字体、Anysearch 联网搜索、原生导出桥，以及对应的界面与构建调整。

转载或修改请保留原作者署名与许可证，并写明改动内容。
