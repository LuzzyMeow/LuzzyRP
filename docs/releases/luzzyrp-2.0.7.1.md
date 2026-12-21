<p align="center">
  <img src="https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.7.1/LuzzyRP-2.0.7.1-hero.png" alt="LuzzyRP 2.0.7.1 · 长对话更快，备份更稳" width="100%">
</p>

# LuzzyRP 2.0.7.1 · 长对话更快，备份更稳

**LuzzyRP 是一款把 RP-Hub 网页前端封装进 Android WebView 的角色扮演工作台。** 你可以在同一应用里导入或制作角色卡、维护世界书与分支聊天、使用基础与增强记忆、通过 Anysearch 查资料、把角色卡与聊天记录导出到本机，也可以通过设置页的“备份与转移”迁移数据。

**2.0.7.1（构建 32）完成 RP-Hub 2.0.7 全量同步。** 上游的性能优化、云端备份并发与事务恢复、生图画风边界和手机端页面修复全部合入；LuzzyRP 的 Anysearch、原生导出、本地字体与运行时库继续保留，并为角色卡工坊补齐 localforage、daisyUI 本地依赖与异步导出等待。2.0.6.8 的导出落盘、Anysearch 与 Android 适配全部延续。

版本 `2.0.7.1`，`versionCode` 为 `32`。最终 Debug APK 为 21,218,148 bytes，SHA-256 为 `C31BED8672E36A6F7CD768CBE516B7A0F4A78A0D6DE7621989EA22D4FEC99DBF`。

## 2.0.7.1 更新了什么

<p align="center">
  <img src="https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.7.1/LuzzyRP-2.0.7.1-features.png" alt="LuzzyRP 2.0.7.1 更新全景" width="100%">
</p>

<p align="center"><sub>2.0.7.1 更新全景（自制示意图，非应用截图）</sub></p>

- **上游 2.0.7 性能与存储**：长对话发送前准备与打开记忆页的等待时间缩短 97%，翻看聊天记录加载缩短 36%，检索最近消息与历史消息分别缩短 99% / 67%，批量补录记忆准备缩短 74%（上游公告数据）。列表改为 IndexedDB 按页读写，渲染与检测结果进入有界文本缓存；关键词检索从最近楼层向前扫描，命中足量完全匹配后提前结束。
- **云端备份更稳**：上传与下载使用自适应并发和分片传输，压缩后发送；下载校验大小与 SHA-256，内容不符时要求重试；恢复内容先暂存，最后一笔事务提交，失败整体回滚。
- **手机端与页面修复**：手机端菜单完整显示，弹窗与模型菜单不再遮挡；角色卡工坊标签指示器与模型下拉菜单修复；小说章节意外展开、正文显示不全与检索后跳回章首的问题修复；万象广场地址更新为最新入口。
- **本地资源与加载**：角色卡工坊的 localforage、daisyUI 改为随 APK 打包，marked、DOMPurify、Sortable 继续本地提供；角色卡工坊与小说页的 Google Fonts 改为 `load` 后异步加载，避免外部字体请求拖延 `iframe` 加载遮罩。
- **LuzzyRP 定制保持**：Anysearch 匿名额度可搜索与读取网页；角色卡 JSON / PNG 与全部分支聊天经 `LuzzyExportNative` 写入 `Download/LuzzyRP/`；默认阿里巴巴普惠体 3.0、工具默认全开与一次性迁移、返回键、系统栏 insets、SAF 文件选择器均保留。

## 2.0.7.1 本次更新

1. **上游 2.0.7 合入**：`app/src/main/assets/rphub` 对齐 RP-Hub 2.0.7。`data-services.js` 支持列表按页存储并新增批量恢复事务；`runtime-services.js` 与 `core-utils.js` 接入文本缓存；长对话处理与关键词检索按时间片让出主线程；`cloud-backup.js` 改为自适应并发与分片下载，恢复落盘改为最后单事务提交。
2. **页面与交互修复**：`styles.css`、`ui-components.js`、`character/index.html` 与 `novel/index.html` 随上游修复移动端菜单、弹窗层级、工坊标签指示器、模型菜单遮挡，以及小说章节展开、正文截断与检索定位问题；生图画风切换只影响新图与手动重画，旧图保持原样。
3. **既有定制移植**：Anysearch 替换 Tavily 并更新工具设置与默认启用逻辑；旧版“三项全关”配置迁移到 `defaultsVersion: 2`；`core-utils.js` 保留 `downloadBlob` 原生桥路径，角色卡工坊的 JSON、PNG 与选区导出均等待原生保存结果并处理失败；`AnysearchBridge.kt` 客户端标识更新为 `LuzzyRP/2.0.7.1`。
4. **子页面本地化**：`character/index.html` 增加本地 localforage 与 daisyUI 引用，`novel/index.html` 继续使用本地 marked；两页外部字体链接改为加载完成后经 `requestIdleCallback` 注入，支持 `setTimeout` 回退与错误清理。
5. **Android 壳与版本**：`versionName` 更新为 `2.0.7.1`，`versionCode` 更新为 `32`，WebView UA 后缀同步为 `LuzzyRP/2.0.7.1`；继续只构建 debug APK。
6. **文档与发布素材**：更新 `README.md`、`AGENTS.md` 与 `docs/rp-hub-development.md`，重拍 7 张模拟器界面截图，并新增 Hero、功能全景与 Banner 三张自制发布示意图。

## 下载

| 项目 | 内容 |
|---|---|
| 安装包 | `LuzzyRP-2.0.7.1-debug.apk`（Android Debug APK） |
| 版本 | 2.0.7.1（versionCode 32） |
| 包名 | `com.luzzymeow.luzzyrp.debug` |
| 最低系统 | Android 8.0（API 26），targetSdk 37 |
| 文件大小 | 21,218,148 bytes（约 20.2 MiB / 21.2 MB） |
| SHA-256 | `C31BED8672E36A6F7CD768CBE516B7A0F4A78A0D6DE7621989EA22D4FEC99DBF` |

versionCode: 32

SHA-256: C31BED8672E36A6F7CD768CBE516B7A0F4A78A0D6DE7621989EA22D4FEC99DBF

本版本只提供 debug APK，使用 Android 调试证书签名。升级时直接覆盖安装，聊天、角色卡与设置会保留；先卸载再安装会清空应用数据，升级前建议自行备份。主界面与子页面仍需联网加载 Vue 3 与 Tailwind CSS；marked、DOMPurify、Sortable、localforage、daisyUI 与默认 UI 字体已随 APK 本地提供。

## 验证

- **构建核对**：`:app:assembleDebug --no-daemon` 构建成功（36 tasks，exit 0）；`aapt2 dump badging` 确认包名 `com.luzzymeow.luzzyrp.debug`、versionCode `32`、versionName `2.0.7.1`、minSdk `26`、targetSdk `37`；`apksigner` 确认与 `v2.0.6.8` 使用同一张调试证书（V2 证书 SHA-256 `81407602512c9087a85962ba400b581255e8168abdeaf485f711fc0104dd10a1`），可覆盖安装保留数据。
- **静态检查**：`app/src/main/assets/rphub` 下全部 JS 通过 `node --check`；`git diff --check`、README 本地链接与 SVG XML 校验通过。
- **模拟器实测**（Android 35 x86_64，1080×2400 @420dpi）：启动与 RP-Hub 2.0.7 公告、保存用户、首页、角色卡管理、新建角色卡、强制停止重开后的数据持久化、对话页、主导航、添加角色卡、设置页与高级设置页正常；角色卡工坊与小说页均在 2 秒内退出加载遮罩。
- **原生桥与导出**：`LuzzyAnysearchNative.request('search', ...)` 匿名额度返回 HTTP 200、`code=0` 与 2 条结果；`RPHubCardUtils.downloadBlob` 写入测试文件并回读一致；角色卡工坊 UI JSON 导出生成 `Download/LuzzyRP/character.json`（241 bytes）且弹窗正常关闭。测试文件均已清理。
- **尚未端到端验证**：角色卡 PNG 与全部分支聊天 `.jsonl` 的 UI 导出、真实模型聊天、云端备份上传/下载、真实生图与旧版 WebView 兼容性（`NOT_RUN`）。

## 说明

- 本次发布附带三张自制示意图（非应用截图）：`LuzzyRP-2.0.7.1-hero.png`、`LuzzyRP-2.0.7.1-features.png`、`LuzzyRP-2.0.7.1-banner.png`。
- 项目介绍、界面截图与构建方式见 [README.md](https://github.com/LuzzyMeow/LuzzyRP/blob/v2.0.7.1/README.md)；壳层与前端维护说明见 [docs/rp-hub-development.md](https://github.com/LuzzyMeow/LuzzyRP/blob/v2.0.7.1/docs/rp-hub-development.md)。
- 云端备份依赖 `rphub-update-api` 指向的服务与网络；Vue 3 与 Tailwind CSS 仍从 CDN 加载，外部字体不可用时自动回退，不影响页面打开。
- `app/src/main/assets/rphub/` 的 RP-Hub 前端按 CC BY-NC 4.0 授权，不可商用；LuzzyRP 的 Android 外壳按 AGPL-3.0 授权。

<p align="center">
  <img src="https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.7.1/LuzzyRP-2.0.7.1-banner.png" alt="LuzzyRP 2.0.7.1" width="100%">
</p>
