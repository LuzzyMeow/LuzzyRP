<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="LuzzyRP" />

# LuzzyRP

在 Android 上跑角色扮演的两个应用：网页版的 **LuzzyRP**，原生版的 **LuzzyRi**。

[![Release](https://img.shields.io/github/v/release/LuzzyMeow/LuzzyRP?style=flat-square&label=release&color=D98B4B)](https://github.com/LuzzyMeow/LuzzyRP/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-5E9C6A?style=flat-square)
![Debug APK](https://img.shields.io/badge/APK-debug-8C8C8C?style=flat-square)

[下载](https://github.com/LuzzyMeow/LuzzyRP/releases/latest) · [更新记录](https://github.com/LuzzyMeow/LuzzyRP/releases) · [反馈问题](https://github.com/LuzzyMeow/LuzzyRP/issues)

</div>

<br />

| | LuzzyRP | LuzzyRi |
| :-- | :-- | :-- |
| 是什么 | [RP-Hub](https://github.com/STA1N156/RP-Hub) 网页前端的 Android 封装 | 在 [RikkaHub](https://github.com/rikkahub/rikkahub) 上改出来的原生应用 |
| 界面 | RP-Hub 原样，WebView 渲染 | Jetpack Compose |
| 当前源码版本 | `2.0.6.8` | `1.1.28` |
| 包名 | `com.luzzymeow.luzzyrp` | `com.luzzymeow.luzzyrp.rikkahub` |
| 源码 | 仓库根目录 | [`rikkahub/`](rikkahub) |

两个应用包名不同，可以装在同一台手机上。

## LuzzyRP

RP-Hub 2.0.6 的前端整份打包进 APK，界面和逻辑都由它负责。Kotlin 这层只管启动、解压资源、文件选择、下载导出和几座受限的原生桥。

在 RP-Hub 原有功能之外，多了这些：

- 角色卡（JSON / PNG）和全部分支的聊天记录可以导出到 `Download/LuzzyRP/`
- Anysearch 联网搜索，不填 Key 也能用
- LuzzyRi 数据与供应商完全独立，不再自动读取或互相同步
- 默认字体换成阿里巴巴普惠体 3.0

前端的 Vue、Tailwind 和部分字体仍从 CDN 加载，所以打开应用时要有网络。

## LuzzyRi

LuzzyRi 1.1.28（136）：RTK 工具输出压缩与记忆召回改为后台静默执行，不再显示压缩状态、节省统计、原始输出入口或召回审计节点；STA1N、SSLL、DeepSeek 三个内置聚合站只保留一套多 Key 编辑器，已保存的单 Key 可导入多 Key 列表。`bilibili_video` 现在会先尝试 WBI 播放器接口，再回退普通播放器接口，明确区分无字幕、需要登录和读取失败，可返回人工或 AI 字幕轨道、语言、文本，并导出 SRT/VTT 附件；内置 B 站登录页检测到登录成功后自动保存 Cookie 并返回。工具只发送只读请求，Cookie 不进入工具输出或日志。1.1.27 的独立启动开屏与圆形扩散交接、1.1.22 的多协议多密钥供应商、目标/计划/待办面板、数据独立与 Craft 安装信息保持不变。

- 导入酒馆 PNG / JSON 角色卡，卡里的世界书一起导入，插入顺序和常驻开关都保留，只绑定这张卡
- 消息里的 `div` / HTML 面板直接渲染，`<img="表情名">` 会换成卡内对应的图片
- 记忆沿用 RP-Hub 的做法：逐轮总结，配合向量模型召回（相似度 ≥ 0.6 才用，按相似度取前 10 条，不够就少给），每个会话单独记
- 角色头像可以当聊天背景，头像位置能调
- 开场白里的 `{{user}}` / `{{char}}` 显示时替换成真实名字
- 引号、括号里的对白支持高亮，括号颜色遵循已保存的设置
- 搜索默认用 Anysearch；工具调用可以设成「强制」
- 工作 → Craft 可安装 Python、WordCraft、GridCraft、PdfCraft、DeckCraft、PhotoCraft、FilmCraft、SoundCraft，支持检查更新与失败回滚
- 工作区和聊天附件里的 PDF、Office、表格、Markdown/HTML、图片、音频、视频直接在应用内预览
- 角色工具页默认关闭的“媒体 → B站视频”，可在内置鹿溪或自定义角色上手动开启
- 设置 → 迁移，可读取本机的 LuzzyRP 和 RikkaHub 数据或选择备份文件

## 安装

在 [Releases](https://github.com/LuzzyMeow/LuzzyRP/releases/latest) 下载 APK，用手机直接打开安装。

目前只发 debug 包，用 Android 调试证书签名。升级时直接覆盖安装，聊天和角色卡都在；先卸载再装会清空数据。

## 从源码构建

需要 JDK 21 和 Android SDK 37。

```powershell
# LuzzyRP
.\gradlew.bat :app:assembleDebug
# 输出：app\build\outputs\apk\debug\app-debug.apk

# LuzzyRi（首次构建前先在 rikkahub\web-ui 里执行 pnpm install）
cd rikkahub
.\gradlew.bat :app:assembleGithubDebug
# 输出：rikkahub\app\build\outputs\apk\github\debug\app-github-universal-debug.apk
```

LuzzyRi 需要 `rikkahub/app/google-services.json` 才能构建。仓库不带这个文件，用任意占位配置即可，应用里的统计和崩溃上报都已关闭。

<details>
<summary>版本号怎么定</summary>

<br />

- **LuzzyRP** 的前三位跟着 RP-Hub 走，第四位是这边自己的发布序号。`2.0.6.8` 就是基于 RP-Hub 2.0.6 的第 8 次发布。
- **LuzzyRi** 有自己的版本线，从 `1.0.0` 开始，和 RikkaHub 的版本号无关。
- 两个应用在同一个 Release 里发布，tag 用 LuzzyRP 的版本号。

</details>

## 许可

- `app/src/main/assets/rphub/` 是 RP-Hub 的前端，作者 STA1N156，按 [CC BY-NC 4.0](LICENSE) 授权，**不可商用**
- LuzzyRP 的 Android 外壳按 [AGPL-3.0](LICENSE-AGPL-3.0) 授权
- `rikkahub/` 基于 RikkaHub，按 [AGPL-3.0](rikkahub/LICENSE) 授权

转载或修改请保留原作者署名和许可证，并写明改了什么。

---

> **LuzzyRi 已独立为单独仓库**：LuzzyRi（Android 应用，原 `rikkahub/`）现位于 https://github.com/LuzzyMeow/LuzzyRi 。本仓库保留 LuzzyRP 产品与历史。
