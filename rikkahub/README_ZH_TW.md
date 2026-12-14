<div align="center">
  <img src="docs/icon.png" alt="LuzzyRi 圖示" width="100" />
  <h1>LuzzyRi</h1>

**適合角色扮演、AI 協作及日常對話的原生 Android 客戶端**

[English](README.md) | 繁體中文 | [简体中文](README_ZH_CN.md)

</div>

> [!IMPORTANT]
> **LuzzyRi 位於 `main` 的 `rikkahub/`，LuzzyRP WebView 版位於同一儲存庫根目錄。**
>
> `LuzzyRP` 受限於 Android WebView 執行環境，在大體量角色卡、多資源渲染、長對話捲動、本機儲存、檔案匯出與背景生成方面均存在明顯的效能與環境瓶頸。`LuzzyRi` 基於原生 Jetpack Compose 架構建置，具備更流暢的捲動與渲染體驗、原生的角色卡與多資源管理、完整的 RP 記憶與向量檢索、UI 腳本與動態 HTML 渲染能力，並支援從 LuzzyRP / RikkaHub 一鍵無縫遷移。

## 🚀 下載

前往 [GitHub Releases](https://github.com/LuzzyMeow/LuzzyRP/releases) 下載最新的 **`LuzzyRi-*-debug.apk`**。

| 原始碼目錄 | 應用名 | 形態 | 推薦度 |
| --- | --- | --- | --- |
| `rikkahub/` | **LuzzyRi** | 原生 Android（Jetpack Compose） | **主力版本** |
| `/` | LuzzyRP | RP-Hub WebView 封裝殼 | 相容維護 |

> [!NOTE]
> 本專案僅發布 Debug 建置包（`com.luzzymeow.luzzyrp.rikkahub.debug`），未上架 Google Play，亦不代表上游 RikkaHub 官方版本。

## ✨ 核心特色

- **Studio 原生介面（`1.1.20`，建置 `128`）**：記憶入口精簡——聊天抽屜移除角色記憶列，聊天選單移除 Memory 項；普通模式記憶檔案在角色記憶頁直接顯示正文前三條條目；內建鹿溪的時間提醒間隔預設 1 分鐘。先前的 Studio 主題與 Craft 國內網路強化保持不變。
- 💌 **完整角色卡生態匯入**：支援酒館 V2/V3 PNG、JSON 以及 **RisuAI CharX Embedded JPEG（`.jpeg` / `.charx`）**，自動提取頭像、多套角色立繪/擴充資源、角色設定、世界書、背景嵌入腳本、正則與觸發腳本並自動綁定到該角色。
- 🧩 **UI 腳本與動態 HTML 面板**：內建獨立的 UI 腳本管理（支援變數系統與變數分析模型、背景嵌入腳本含 `{{bg::name}}` / `{{audio::name}}`、角色級正則群組與 Lua/巨集觸發器），支援角色開場白與聊天訊息中的動畫 HTML 與互動按鈕。
- 🧠 **RP-Hub 逐輪總結與增強向量記憶**：按會話嚴格隔離，支援逐輪總結、二次壓縮、增強模式向量召回、`[M#]` 可點擊引用溯源與壓縮預測統計。
- 📚 **預設、世界書與 RP 工具**：內建 RP-Hub / Luzzy 預設體系、世界書多角色綁定、關鍵詞檢索（RpGrep）與隨機生成（RpRandom），以及開箱即用的 Anysearch 聯網搜尋。
- 🔄 **設定遷移與雙端互通**：支援直接讀取 LuzzyRP 即時交接快照與 RikkaHub 備份/資料庫，保留歷史聊天、角色卡、世界書與記憶。
- 🛠️ **多供應商與完整擴充**：支援 OpenAI、Google、Anthropic 等自訂供應商、MCP、Agent Skills、工作區、AI 翻譯與多端 Web 存取。

## 🛠️ 建置

環境需求：JDK 21、Android SDK（compileSdk 37.2 / targetSdk 37 / minSdk 26）、pnpm（用於 `web-ui`）。

```powershell
cd web-ui
pnpm install --frozen-lockfile
cd ..
.\gradlew.bat :app:assembleGithubDebug --no-daemon --no-configuration-cache
```

建置產物位於 `app/build/outputs/apk/github/debug/app-github-universal-debug.apk`。

## 🙏 致謝與上游

- 上游專案：[RikkaHub](https://github.com/rikkahub/rikkahub)（原作者 re-ovo）
- RP 生態參考：[RP-Hub](https://github.com/STA1N156/RP-Hub) 與 RisuAI CharX V3 規範

## 📄 授權條款

本專案基於 [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0) 開源。
