# AGENTS.md

## 仓库形态

LuzzyRP **永远只保持单 `main` 仓库**，核心工程位于仓库根目录。不创建或保留长期开发分支。

- 临时本地分支只能用于迁移、实验或修复；完成后必须合入 `main` 并删除，不得推送到远程。
- 历史分支和标签可以保留用于追溯，但新开发、发布和文档都必须以 `main` 为唯一入口。

## 当前版本

| 应用名 | 目录 | applicationId | versionName / versionCode |
| --- | --- | --- | --- |
| LuzzyRP | `/` | `com.luzzymeow.luzzyrp` | `2.0.7.1` / `32` |

只发布 debug APK。不要执行 `assembleRelease`、`bundlePlayRelease` 或发布 AAB。

## 版本号规则

- LuzzyRP 的 versionName 固定为 `<上游 RP-Hub 前三段>.<自有第四段>`：前三位必须与当前同步的上游基线一致，只有第四位由我们递增。当前上游为 `2.0.7`；当前源码与对外发布版本均为 `2.0.7.1`。
- versionCode 每次构建并交付时都递增，不跳号、不回退。
- Release tag 使用 LuzzyRP 的 versionName，加 `v` 前缀（如 `v2.0.7.1`），并且必须指向该版本的发布提交；后续文档或仓库结构提交不能被重新打上旧版本 tag。

## 目录结构

```text
/
├── app/                         # RP-Hub Android WebView 壳
├── docs/
│   ├── 00_INDEX.md
│   ├── rp-hub-development.md    # 壳层、前端资源与验证说明
│   ├── releases/                # 各版本 Release 图文文案
│   └── readme/                  # README 与 Release 视觉素材
├── README.md                    # 项目总览
└── AGENTS.md                    # 本文件
```

## 构建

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

## 构建与发布规则

- **每次重新构建并交付 APK 时，必须递增 versionCode 和 versionName 最后一位**，并同步更新版本表、README 和验证记录。
- 未经用户确认的测试包不要放桌面；桌面只保留用户明确确认的最终交付包。
- Release 资产包含 debug APK 与发布示意图：`LuzzyRP-<version>-debug.apk`、`LuzzyRP-<version>-hero.png`、`LuzzyRP-<version>-features.png`、`LuzzyRP-<version>-banner.png`。
- Release 正文保存在 `docs/releases/luzzyrp-<versionName>.md`，沿用新图文格式：顶部 Hero、功能全景图、下载与验证说明、底部 Banner；正文单独保留 `versionCode: <n>` 与 `SHA-256: <hex>` 行，图片只引用本仓库 `releases/download/` 资产。
- 正式发布 GitHub Release 前须取得用户明确授权；发布后核对 tag 指向、资产数量、文件名、大小与 SHA-256。
- 发布后检查 GitHub Release 的资产状态、版本号、大小和 SHA256。
- 不把 APK、`build/`、`.gradle/`、`.kotlin/`、`local.properties`、`keystore.properties`、`.env` 或本地密钥提交到仓库。

## 文档

- 根 `README.md` 必须描述 LuzzyRP、目录结构、版本、构建方式和最新 Release，保持可读、可扫描、不过度堆砌。
- 壳层桥接、前端资源、导出和验证规则见 `docs/rp-hub-development.md`。
- 修改行为时同步更新对应 README / AGENTS；不要只改代码而留下过期路径和说明。

## 设备验证

- 视觉与运行时验收统一使用本机 Android 模拟器 `medium_phone`（Android 35 x86_64，1080×2400 @420dpi，ADB 序列 `emulator-5554`）。模拟器入口为 `D:\.Luzzy\Tool\Android\Sdk\emulator\emulator.exe`，硬件加速为 AEHD v2.2；执行前先用 `adb devices -l` 确认状态为 `device`。
- 不再使用手机 ADB 作为默认验收设备；确需真机时必须再次取得用户明确授权。
- 禁止对 Pico/VR 设备执行任何 ADB 命令，包括当前在线的 `PA921BMGL3190210G`。
- 覆盖安装使用 `adb install -r`，默认保留应用数据；模拟器未启动或不可用时设备验证标记 `NOT_RUN`。
- “编译通过”不等于“设备已验证”；未执行的界面与交互必须如实标记 `NOT_RUN`。
