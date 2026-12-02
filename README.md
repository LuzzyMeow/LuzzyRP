<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="88" alt="LuzzyRP" />
&nbsp;&nbsp;&nbsp;&nbsp;
<img src="rikkahub/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="88" alt="LuzzyRi" />

# LuzzyRP Monorepo

**两个 RP 应用，一条 `main` 分支。**

[![Release](https://img.shields.io/github/v/release/LuzzyMeow/LuzzyRP?style=for-the-badge&label=Release)](https://github.com/LuzzyMeow/LuzzyRP/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://www.android.com/)
[![Debug only](https://img.shields.io/badge/Release-Debug%20APK-FFB020?style=for-the-badge)](#下载)
[![License](https://img.shields.io/badge/License-AGPL--3.0%20%2B%20CC%20BY--NC%204.0-3E6389?style=for-the-badge)](#许可证与上游)

</div>

> [!IMPORTANT]
> 本仓库从 `v2.0.7.2` 起只维护 **单 `main` 分支**。RP-Hub 位于仓库根目录，LuzzyRi 位于 `rikkahub/` 子目录；不再创建长期平行的 `rp-hub` / `rikkahub` 远程分支。

## 下载

最新统一下载页：[**GitHub Releases · v2.0.7.2**](https://github.com/LuzzyMeow/LuzzyRP/releases/tag/v2.0.7.2)

| 应用 | 版本 | 安装包 | 说明 |
| --- | --- | --- | --- |
| **LuzzyRP** | `2.0.7.2 / 29` | [`LuzzyRP-2.0.7.2-debug.apk`](https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.7.2/LuzzyRP-2.0.7.2-debug.apk) | RP-Hub WebView 壳，应用名 `LuzzyRP` |
| **LuzzyRi** | `1.0.38 / 39` | [`LuzzyRi-1.0.38-debug.apk`](https://github.com/LuzzyMeow/LuzzyRP/releases/download/v2.0.7.2/LuzzyRi-1.0.38-debug.apk) | RikkaHub 二创版，应用名 `LuzzyRi` |

两个包都是 **debug APK**，可以并存安装；覆盖安装请使用 `adb install -r` 以保留应用数据。

## 项目全景

<div align="center">

| RP-Hub 外壳 | LuzzyRi 原生应用 |
| :---: | :---: |
| 以 WebView 承载 RP-Hub 前端 | Jetpack Compose 原生聊天与角色卡 |
| 角色卡、世界书、剧情分支、记忆 | RP 记忆、嵌入向量、配置迁移 |
| Anysearch、文件导入、导出、互通快照 | HTML 面板、内联图片、可调工具策略 |

</div>

### LuzzyRP

RP-Hub 的 Android WebView 封装。业务界面来自打包后的 RP-Hub 静态资源，Kotlin 壳负责启动、资源解压、文件选择、下载、导出、系统栏适配和受限原生桥。

- 角色卡、世界书、正则、剧情分支、记忆、联网搜索。
- 角色卡 JSON / PNG / 全部分支聊天记录导出。
- 与 LuzzyRi 的快照迁移和供应商同步。
- 本地阿里巴巴普惠体 3.0。

### LuzzyRi

基于 RikkaHub 的 LuzzyRP 原生二创版。保留 RikkaHub 的模型、供应商和工具能力，并在其上实现 RP 角色卡与记忆体验。

- 酒馆 PNG / JSON 角色卡与世界书导入。
- `<img="名称">`、`div` / HTML 面板和翻译内容内联渲染。
- RP-Hub 逐轮记忆 + 增强向量召回。
- Luzzy 预设、角色头像、括号高亮、系统级 `show_image`。
- 与 LuzzyRP 双端配置迁移、供应商同步和单端降级。

## 仓库地图

```text
LuzzyRP/
├── app/                         # LuzzyRP / RP-Hub WebView 壳
├── gradle/
├── docs/
│   └── rp-hub-development.md    # RP-Hub 详细开发说明
├── rikkahub/                    # LuzzyRi 完整多模块工程
│   ├── app/
│   ├── ai/
│   ├── search/
│   ├── web-ui/
│   └── AGENTS.md
├── README.md
└── AGENTS.md                    # 单 main 仓库与构建规则
```

## 构建

### LuzzyRP

```powershell
cd D:\.Luzzy\LuzzyRP
$env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
$env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
.\gradlew.bat :app:assembleDebug --no-daemon
```

产物：

```text
app/build/outputs/apk/debug/app-debug.apk
```

### LuzzyRi

```powershell
cd D:\.Luzzy\LuzzyRP\rikkahub
$env:JAVA_HOME = 'D:\.Luzzy\Tool\Java\jdk-21'
$env:GRADLE_USER_HOME = 'D:\.Luzzy\Tool\Gradle'
.\gradlew.bat :app:assembleGithubDebug --no-daemon
```

产物：

```text
rikkahub/app/build/outputs/apk/github/debug/app-github-universal-debug.apk
```

> 只构建 debug。不要在未明确要求时执行 `assembleRelease`、`bundlePlayRelease` 或发布 AAB。

## 版本号

- **LuzzyRP**：`<上游前三段>.<自有第四段>`。前三位始终与同步的 RP-Hub 上游一致，只有第四位由我们递增；当前上游 `2.0.7`，本项目 `2.0.7.2`。
- **LuzzyRi**：独立版本线，从 `1.0.0` 开始，当前 `1.0.38`。
- 每次交付递增 `versionCode` 和 versionName 最后一段；Release 标签使用 LuzzyRP 版本号（如 `v2.0.7.2`）。

## 设计原则

- **单一入口**：所有功能、文档和发布都从 `main` 进入；长期并行分支不再使用。
- **数据优先**：覆盖安装、迁移和同步不主动破坏角色卡、会话与记忆。
- **最小定制**：LuzzyRi 优先在 RikkaHub 上做可合并的最小改动，避免阻断上游更新。
- **静态可验证**：每次交付至少完成对应 Gradle 构建；没有真机证据的交互不写成“已验证”。
- **安全默认值**：角色头像、联网搜索和 RP 工具按 LuzzyRP 的使用场景启用；用户显式关闭的值不被静默重置。

## 许可证与上游

- RP-Hub 外壳与相关材料：见根目录 [`LICENSE`](LICENSE) / [`LICENSE-AGPL-3.0`](LICENSE-AGPL-3.0)。
- LuzzyRi 基于 [RikkaHub](https://github.com/rikkahub/rikkahub)，其许可证与上游声明保留在 `rikkahub/` 子工程。
- RP-Hub 前端基线：[STA1N156/RP-Hub](https://github.com/STA1N156/RP-Hub)。

使用、修改或分发时请保留上游署名与许可证文本，并标明你的修改。

---

<div align="center">

**在 `main` 里维护两个应用，在同一个 Release 里交付两个 debug 包。**

[Releases](https://github.com/LuzzyMeow/LuzzyRP/releases) · [Issues](https://github.com/LuzzyMeow/LuzzyRP/issues) · [AGENTS.md](AGENTS.md)

</div>
