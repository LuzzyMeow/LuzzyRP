<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="104" alt="LuzzyRP" />

# LuzzyRP

**一个仓库，两个 RP 应用。**

[![Release](https://img.shields.io/github/v/release/LuzzyMeow/LuzzyRP?label=release&color=E8A15A)](https://github.com/LuzzyMeow/LuzzyRP/releases)
[![Debug APK](https://img.shields.io/badge/package-debug%20APK-B07A4A)](https://github.com/LuzzyMeow/LuzzyRP/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84)](https://www.android.com/)

</div>

---

## 两个应用

### LuzzyRP

RP-Hub 的 Android 外壳。界面由打包进 APK 的 RP-Hub 前端提供，Kotlin 层负责启动、资源解压、文件选择、下载导出和受限原生桥。

- 角色卡、世界书、正则、剧情分支、记忆、联网搜索
- 角色卡 JSON / PNG 与全部分支聊天记录导出
- 与 LuzzyRi 的角色、世界书、会话、记忆快照迁移
- 与 LuzzyRi 的供应商双向同步，离线时保持本机配置
- 内置阿里巴巴普惠体 3.0 与 Anysearch

`com.luzzymeow.luzzyrp` · `2.0.6.7` / `30` · 源码在仓库根目录

### LuzzyRi

基于 RikkaHub 的原生二创版。保留 RikkaHub 的模型、供应商与工具能力，并在其上实现完整的 RP 角色卡与记忆体验。

- 酒馆 PNG / JSON 角色卡与世界书导入，世界书只绑定当前角色
- 对话内 `div` / HTML 面板、`<img="名称">` 占位符与图片渲染
- RP-Hub 逐轮记忆、增强向量召回、会话级记忆
- Anysearch 默认搜索服务商，支持匿名与 API Key
- 角色头像背景、头像位置调整、占位符替换、括号高亮
- 与 LuzzyRP 的配置直读迁移、供应商同步和单端降级

`com.luzzymeow.luzzyrp.rikkahub` · `1.0.38` / `39` · 源码在 `rikkahub/`

---

## 下载

最新版本：[**v2.0.6.7**](https://github.com/LuzzyMeow/LuzzyRP/releases/tag/v2.0.6.7)

| 应用 | 版本 | 安装包 |
| --- | --- | --- |
| LuzzyRP | `2.0.6.7` / `30` | [`LuzzyRP-2.0.6.7-debug.apk`](https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.6.7/LuzzyRP-2.0.6.7-debug.apk) |
| LuzzyRi | `1.0.38` / `39` | [`LuzzyRi-1.0.38-debug.apk`](https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.6.7/LuzzyRi-1.0.38-debug.apk) |

两个包都是 debug APK，包名不同，可以并存安装。覆盖安装使用 `adb install -r` 可保留应用数据。

---

## 仓库结构

```text
LuzzyRP/
├── app/                       LuzzyRP：RP-Hub WebView 外壳
├── rikkahub/                  LuzzyRi：RikkaHub 完整多模块工程
│   ├── app/                   Compose UI、角色卡、世界书、记忆
│   ├── ai/  search/  web-ui/
│   └── AGENTS.md              LuzzyRi 子工程规则
├── docs/
│   └── rp-hub-development.md  RP-Hub 外壳开发说明
├── README.md
└── AGENTS.md                  仓库、构建与发布规则
```

仓库只维护一条 `main`。不再创建 `rp-hub`、`rikkahub` 等长期并行分支。

---

## 构建

**LuzzyRP**

```powershell
cd D:\.Luzzy\LuzzyRP
$env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
$env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
.\gradlew.bat :app:assembleDebug --no-daemon
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

**LuzzyRi**

```powershell
cd D:\.Luzzy\LuzzyRP\rikkahub
$env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
$env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
.\gradlew.bat :app:assembleGithubDebug --no-daemon
```

产物：`rikkahub/app/build/outputs/apk/github/debug/app-github-universal-debug.apk`

只构建 debug。不要执行 `assembleRelease`、`bundlePlayRelease` 或发布 AAB。

---

## 版本号

| 应用 | 规则 | 当前 |
| --- | --- | --- |
| LuzzyRP | 前三位跟随上游 RP-Hub，第四位是本项目发布序号 | 上游 `2.0.6` → `2.0.6.7` |
| LuzzyRi | 独立版本线，从 `1.0.0` 开始 | `1.0.38` |

每次交付同时递增 `versionCode` 和 versionName 最后一段。Release 标签使用 LuzzyRP 版本号，例如 `v2.0.6.7`。

---

## 许可与上游

- 根目录 [`LICENSE`](LICENSE) / [`LICENSE-AGPL-3.0`](LICENSE-AGPL-3.0)
- LuzzyRi 基于 [RikkaHub](https://github.com/rikkahub/rikkahub)，许可证保留在 `rikkahub/`
- RP-Hub 前端基线：[STA1N156/RP-Hub](https://github.com/STA1N156/RP-Hub)

使用、修改或分发时请保留上游署名与许可证文本，并标明你的修改。
