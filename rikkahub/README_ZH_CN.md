<div align="center">
  <img src="docs/icon.png" alt="LuzzyRi 图标" width="100" />
  <h1>LuzzyRi</h1>

**适合角色扮演、AI 协作和日常对话的原生 Android 客户端**

[English](README.md) | [繁體中文](README_ZH_TW.md) | 简体中文

</div>

> [!IMPORTANT]
> **LuzzyRi 位于 `main` 的 `rikkahub/`，LuzzyRP WebView 版位于同一仓库根目录。**
>
> `LuzzyRP` 受限于 Android WebView 运行环境，在大体量角色卡、多资源渲染、长对话滚动、本地存储、文件导出、后台生成与系统集成方面均存在明显的性能与环境瓶颈。`LuzzyRi` 基于原生 Jetpack Compose 架构构建，拥有更流畅的滚动与渲染性能、原生的角色卡与多资源管理、完整的 RP 记忆与向量检索、UI 脚本与动态 HTML 渲染能力，并支持从 LuzzyRP / RikkaHub 一键无缝迁移。

## 🚀 下载

前往 [GitHub Releases](https://github.com/LuzzyMeow/LuzzyRP/releases) 下载最新的 **`LuzzyRi-*-debug.apk`**。

| 源码目录 | 应用名 | 形态 | 推荐度 |
| --- | --- | --- | --- |
| `rikkahub/` | **LuzzyRi** | 原生 Android（Jetpack Compose） | **主力版本** |
| `/` | LuzzyRP | RP-Hub WebView 封装壳 | 兼容维护 |

> [!NOTE]
> 本项目仅发布 Debug 构建包（`com.luzzymeow.luzzyrp.rikkahub.debug`），未上架 Google Play，亦不代表上游 RikkaHub 官方版本。

## ✨ 核心特性

- **Studio 原生界面（`1.1.20`，构建 `128`）**：记忆入口精简——聊天抽屉移除角色记忆行，聊天菜单移除 Memory 项；普通模式记忆文件在角色记忆页直接展示正文前三条条目；内置鹿溪的时间提醒间隔默认 1 分钟。此前的 Studio 主题与 Craft 国内网络加固保持不变。
- 💌 **完整角色卡生态导入**：支持酒馆 V2/V3 PNG、JSON 以及 **RisuAI CharX Embedded JPEG（`.jpeg` / `.charx`）**，自动提取头像、多套角色立绘/扩展资源、角色设定、世界书、背景嵌入脚本、正则与触发脚本并自动绑定到该角色。
- 🧩 **UI 脚本与动态 HTML 面板**：内置独立的 UI 脚本管理（支持变量系统与变量分析模型、背景嵌入脚本含 `{{bg::name}}` / `{{audio::name}}`、角色级正则组与 Lua/宏触发器），支持角色开场白与聊天消息中的动画 HTML 与交互按钮。
- 🧠 **RP-Hub 逐轮总结与增强向量记忆**：按会话严格隔离，支持逐轮总结、二次压缩、增强模式向量召回、`[M#]` 可点击引用溯源与压缩预测统计。
- 📚 **预设、世界书与 RP 工具**：内置 RP-Hub / Luzzy 预设体系、世界书多角色绑定、关键词检索（RpGrep）与随机生成（RpRandom），以及开箱即用的 Anysearch 联网搜索。
- 🔄 **配置迁移与双端互通**：支持直接读取 LuzzyRP 实时交接快照与 RikkaHub 备份/数据库，保留历史聊天、角色卡、世界书与记忆。
- 🛠️ **多供应商与完整扩展**：支持 OpenAI、Google、Anthropic 等自定义供应商、MCP、Agent Skills、工作区、AI 翻译与多端 Web 访问。

## 🛠️ 构建

环境要求：JDK 21、Android SDK（compileSdk 37.2 / targetSdk 37 / minSdk 26）、pnpm（用于 `web-ui`）。

```powershell
# 首次构建前安装 web-ui 依赖
cd web-ui
pnpm install --frozen-lockfile
cd ..

# 构建 Debug APK
.\gradlew.bat :app:assembleGithubDebug --no-daemon --no-configuration-cache
```

构建产物位于 `app/build/outputs/apk/github/debug/app-github-universal-debug.apk`。

## 🙏 致谢与上游

- 上游项目：[RikkaHub](https://github.com/rikkahub/rikkahub)（原作者 re-ovo）
- RP 生态参考：[RP-Hub](https://github.com/STA1N156/RP-Hub) 与 RisuAI CharX V3 规范

## 📄 许可证

本项目基于 [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0) 开源。
