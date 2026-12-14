<div align="center">
  <img src="docs/icon.png" alt="LuzzyRi Icon" width="100" />
  <h1>LuzzyRi</h1>

**A native Android client for roleplay, AI-assisted work and chat**

[简体中文](README_ZH_CN.md) | [繁體中文](README_ZH_TW.md) | English

</div>

> [!IMPORTANT]
> **LuzzyRi is the native Android app in `rikkahub/`; LuzzyRP is the WebView app at the repository root. Both are maintained on `main`.**
>
> Due to Android WebView runtime constraints, `LuzzyRP` suffers from noticeable performance and environment limitations on large character cards, multi-asset rendering, long chat histories, local storage, file export, and background generation. `LuzzyRi` is built natively with Jetpack Compose for smoother scrolling and rendering, native character card & asset management, full RP memory with vector recall, UI scripts with animated HTML rendering, and one-click migration from LuzzyRP / RikkaHub.

## 🚀 Download

Download the latest **`LuzzyRi-*-debug.apk`** from [GitHub Releases](https://github.com/LuzzyMeow/LuzzyRP/releases).

| Source directory | App Name | Architecture | Recommendation |
| --- | --- | --- | --- |
| `rikkahub/` | **LuzzyRi** | Native Android (Jetpack Compose) | **Primary app** |
| `/` | LuzzyRP | RP-Hub WebView Wrapper | Legacy compatibility |

> [!NOTE]
> Only Debug APKs (`com.luzzymeow.luzzyrp.rikkahub.debug`) are published here. This is a community fork and is not an official upstream RikkaHub release.

## ✨ Highlights

- **Studio UI (`1.1.20`, build `128`)**: Memory entry cleanup — the chat drawer no longer shows the character-memory row and the chat overflow menu no longer shows a Memory item; normal-mode memory files surface their first three body entries on the character memory page; the built-in Lucxi assistant defaults to a 1-minute time-reminder interval. Earlier Studio theme and domestic Craft network hardening remain.
- 💌 **Full Character Card Import**: Supports SillyTavern V2/V3 PNG, JSON, and **RisuAI CharX Embedded JPEG (`.jpeg` / `.charx`)**, automatically importing avatars, multi-portraits/assets, definitions, lorebooks, background embed scripts, regex rules, and trigger scripts with automatic per-character binding.
- 🧩 **UI Scripts & Animated HTML Panels**: Dedicated UI Script manager (variable system & analysis model, background embed scripts with `{{bg::name}}` / `{{audio::name}}`, character-bound regex groups, and Lua/macro triggers) supporting animated HTML and interactive buttons in greetings and chat messages.
- 🧠 **RP-Hub Turn-by-Turn & Vector Memory**: Per-conversation isolated summaries, secondary consolidation, enhanced embedding recall, clickable `[M#]` source citations, and compression forecasting.
- 📚 **Presets, Lorebooks & RP Tools**: Built-in RP-Hub / Luzzy presets, multi-character lorebook binding, RpGrep & RpRandom tools, and ready-to-use Anysearch web search.
- 🔄 **Seamless Migration**: Direct live snapshot import from LuzzyRP and backup/database import from RikkaHub.
- 🛠️ **Multi-Provider & Extensible**: Supports OpenAI, Google, Anthropic, custom providers, MCP, Agent Skills, Workspaces, AI translation, and Web UI access.

## 🛠️ Build

Requirements: JDK 21, Android SDK (compileSdk 37.2 / targetSdk 37 / minSdk 26), and pnpm (for `web-ui`).

```bash
cd web-ui && pnpm install --frozen-lockfile && cd ..
./gradlew :app:assembleGithubDebug --no-daemon --no-configuration-cache
```

Output APK: `app/build/outputs/apk/github/debug/app-github-universal-debug.apk`.

## 🙏 Credits

- Upstream project: [RikkaHub](https://github.com/rikkahub/rikkahub) by re-ovo
- RP ecosystem references: [RP-Hub](https://github.com/STA1N156/RP-Hub) and the RisuAI CharX V3 specification

## 📄 License

Licensed under the [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0).
