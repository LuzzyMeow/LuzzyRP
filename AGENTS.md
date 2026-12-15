# AGENTS.md

## 仓库形态

LuzzyRP **永远只保持单 `main` 仓库**，不再创建或保留远程 `rp-hub`、`rikkahub` 等长期分支。

- RP-Hub 子工程位于仓库根目录，源码和 Gradle 根工程保持原路径。
- LuzzyRi 子工程位于 `rikkahub/`，是完整的 RikkaHub 多模块 Gradle 工程。
- 临时本地分支只能用于迁移、实验或修复；完成后必须合入 `main` 并删除，不得推送到远程。
- 历史分支和标签可以保留用于追溯，但新开发、发布和文档都必须以 `main` 为唯一入口。

## 当前版本

| 子工程 | 目录 | 应用名 | applicationId | versionName / versionCode |
| --- | --- | --- | --- | --- |
| RP-Hub | `/` | `LuzzyRP` | `com.luzzymeow.luzzyrp` | `2.0.6.8` / `31` |
| LuzzyRi | `/rikkahub/` | `LuzzyRi` | `com.luzzymeow.luzzyrp.rikkahub` | `1.1.28` / `136` |

两个应用都只发布 debug APK。不要执行 `assembleRelease`、`bundlePlayRelease` 或发布 AAB。

## 版本号规则

- LuzzyRP 的 versionName 固定为 `<上游 RP-Hub 前三段>.<自有第四段>`：前三位必须与当前同步的上游基线一致，只有第四位由我们递增。当前上游为 `2.0.6`；最近内部构建为 `2.0.6.7`，本次对外发布为 `2.0.6.8`。
- LuzzyRi 是独立版本线，从 `1.0.0` 开始，不跟随 RikkaHub 上游版本；每次交付递增最后一段。
- 两个应用的 versionCode 每次构建并交付时都递增，不跳号、不回退。
- Release tag 使用 LuzzyRP 的 versionName，加 `v` 前缀（如 `v2.0.6.8`），并且必须指向该版本的发布提交；后续文档或仓库结构提交不能被重新打上旧版本 tag。

## 目录结构

```text
/
├── app/                         # RP-Hub Android WebView 壳
├── rikkahub/                    # LuzzyRi，RikkaHub 上游工程副本
│   ├── app/
│   ├── ai/
│   ├── gradle/
│   └── AGENTS.md
├── docs/
│   └── rp-hub-development.md    # RP-Hub 详细开发说明（历史细节补充）
├── README.md                    # 单仓库总览
└── AGENTS.md                    # 本文件
```

## 构建

### RP-Hub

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
.\gradlew.bat :app:assembleGithubDebug --no-daemon --no-configuration-cache
```

产物：

```text
rikkahub/app/build/outputs/apk/github/debug/app-github-universal-debug.apk
```

## Craft 原生创作工具

- 七款 Craft CLI 的清单位于 `rikkahub/app/src/main/assets/craft/manifest.json`，安装到应用私有 `files/craft/`，通过 `/craft` 只读挂载进 Rootfs。
- 默认关闭，安装后不自动启用；没有 READY 工作区时允许安装并跳过冒烟，首次执行时再解析工作区。内置助手允许手动开启 Craft，这是有意例外。
- 升级必须保留旧版本直到新版本冒烟通过，失败自动回滚；`craft_help/craft_run/craft_read` 是模型可见的三个工具，不走 MCP。
- 原生预览统一位于 `rikkahub/app/src/main/java/me/rerere/rikkahub/ui/pages/preview/`，路由为 `WorkspaceFilePreview` / `LocalFilePreview`；旧版 `.doc/.ppt/.xls` 不强行解析，只提供 Craft 转换或外部打开。
- 清单更新脚本为 `rikkahub/tools/update-craft-manifest.ps1`，同步更新 App assets 与仓库根 `craft/manifest.json`，只生成 diff，不自动提交。

## 构建与发布规则

- **每次重新构建并交付 APK 时，必须递增对应应用的 versionCode 和 versionName 最后一位**，并同步更新版本表、README 和验证记录。
- 未经用户确认的测试包不要放桌面；桌面只保留用户明确确认的最终交付包。
- Release 只附加 debug APK，文件名前缀必须与应用名一致：`LuzzyRP-<version>-debug.apk`、`LuzzyRi-<version>-debug.apk`。
- 发布后检查 GitHub Release 的两个资产状态、版本号、大小和 SHA256。
- 不把 APK、`build/`、`.gradle/`、`.kotlin/`、`local.properties`、`keystore.properties`、`.env` 或本地密钥提交到仓库。
- `rikkahub/app/google-services.json` 是 LuzzyRi 本地构建占位配置，不是真实 Firebase 凭据；不要替换为真实密钥并提交。

## 文档

- 根 `README.md` 必须描述两个应用、目录结构、版本、构建方式和最新 Release，保持可读、可扫描、不过度堆砌。
- RP-Hub 的详细桥接、导出、快照和同步规则见 `docs/rp-hub-development.md`。
- LuzzyRi 的角色卡、HTML/图片渲染、RP 记忆、供应商与迁移规则见 `rikkahub/AGENTS.md`，该文件对 `rikkahub/` 子树生效；LuzzyRi 与 LuzzyRP 数据独立，不再自动同步。
- Operit2 上游只读参考克隆位于 `docs/Operit2/`（提交 `46f252e3`，Flutter + Rust），已在 `.gitignore` 忽略，不在其中开发；对比分析见 `docs/operit/COMPARISON.md`，本地模型落地设计见 `docs/operit/LOCAL_MODELS.md`，静态分析见 `docs/analysis/20261214-static-analysis.md`。
- 修改行为时同步更新对应 README/AGENTS；不要只改代码而留下过期路径和分支说明。

## 设备验证

- 视觉与运行时验收统一使用本机 Android 模拟器 `medium_phone`（Android 35 x86_64，1080×2400 @420dpi，ADB 序列 `emulator-5554`）。模拟器入口为 `D:\.Luzzy\Tool\Android\Sdk\emulator\emulator.exe`，硬件加速为 AEHD v2.2；执行前先用 `adb devices -l` 确认状态为 `device`。
- 不再使用手机 ADB 作为默认验收设备；确需真机时必须再次取得用户明确授权。
- 禁止对 Pico/VR 设备执行任何 ADB 命令，包括当前在线的 `PA921BMGL3190210G`。
- 覆盖安装使用 `adb install -r`，默认保留应用数据；模拟器未启动或不可用时设备验证标记 `NOT_RUN`。
- “编译通过”不等于“设备已验证”；未执行的界面与交互必须如实标记 `NOT_RUN`。
