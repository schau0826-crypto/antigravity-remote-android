# Antigravity Remote Android

English | [简体中文](README.zh-CN.md)

[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Engine](https://img.shields.io/badge/GeckoView-160-FF7139?logo=firefox&logoColor=white)](https://mozilla.github.io/geckoview/)
[![Extension](https://img.shields.io/badge/i18n-Built--in%20%E4%B8%AD%E6%96%87%20v1.3.0-2563EB)](#built-in-chinese-localization-plugin)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

An unofficial, open-source Android client for **Google Antigravity Remote Control**, built on **Mozilla GeckoView 160** and a bundled **WebExtension** (`ag-remote-zh@agremote.local`). It solves the everyday pain points of using the official mobile web dashboard—persistent sign-in, OAuth redirect handling, built-in Simplified Chinese UI localization, full-screen ergonomics, and background-resume stream recovery.

> All authentication, session traffic, and device connections go **directly** through the official [`https://antigravity.google.com/`](https://antigravity.google.com/) endpoints. This app does not proxy traffic, inspect credentials, or modify Antigravity's backend protocol.

---

## Why Use This Instead of a Mobile Browser?

| Pain Point in Mobile Browsers | How This App Solves It |
| :--- | :--- |
| Repeatedly re-opening tabs & re-authenticating | Persistent non-private **GeckoView** profile keeps Google cookies across restarts (`Android WebView` `403 disallowed_useragent` bypassed natively because GeckoView is standard Firefox). |
| Google verification jumping out to external browser | In-app `NavigationDelegate` & OAuth popup overlay keep `accounts.google.*` regional SSO flows (`accounts.google.com.hk`, `google.co.jp`, etc.) inside the app. |
| English-only interface & tiny mobile browser chrome | Built-in **WebExtension** translates 480+ Antigravity UI controls & dynamic badges into Simplified Chinese across both outer shell and inner iframe—with one-tap lossless toggle back to English. |
| Slow cold reloads & frozen streams after backgrounding | Pre-warms `GeckoSession` + static origins on startup, caches versioned assets (`200`/`304`) & JS bytecode locally, hydrates the last telemetry snapshot immediately on cold start, maintains a `45s` HTTP/2 keep-alive heartbeat with **Background Keep-Alive**, and auto-recovers stalled streams while protecting unsent drafts. |

---

## Features

### 1. Persistent Google Login & Safe Navigation
- **Full OAuth Popup Overlay**: Handles `window.open` and multi-step Google SSO verification flows inside an in-app popup `GeckoView`.
- **Smart URL Policy**: Keeps Antigravity (`antigravity.google.com`, `antigravity.static.usercontent.goog`) and Google auth domains in-app; sends external third-party links tapped by the user to the system browser.

### 2. Built-in Chinese Localization Plugin
- **Cross-Frame Coverage (`all_frames: true`)**: Translates both the outer portal and the `antigravity.static.usercontent.goog` chat/workspace iframe.
- **Icon & Code Protection**:
  - Preserves Material Icons / Material Symbols ligatures (no broken icon glyphs) and skips `<code>`, `<pre>`, `<kbd>`, `<textarea>`, Monaco/CodeMirror editors, and `[data-no-translate]` blocks.
  - Protects AI/user conversation prose so only buttons, menus, approval actions, timestamps, and status indicators are localized.
- **Live Lossless Toggle & Custom JSON Dictionary**: Switch between **中文** and **English** instantly without reloading, or add custom JSON overrides in Settings for real-time hot updates via native messaging (`ag_remote_i18n`).

### 3. Immersive Mobile UI, Recent Switcher & Live Context Telemetry
- **Adaptive Light & Dark System Bars**: Automatically matches your phone's light/dark theme with zero clashing top bars.
- **Draggable Right-Edge Floating Handle with Live LED & Context %**: Displays a 4-state live dot (running / waiting / error / idle) and compact context usage `%` badge right on the floating pill; drag vertically to dock anywhere along the right edge.
- **One-Thumb BottomSheet with Context Card & Top-5 Recent Switcher**:
  - **Context & Telemetry Card**: Shows the active model, 4-state status badge, context window progress bar (`used / limit`, compaction count), and cumulative token/cache breakdown (`input`, `cache hit %`, `output`, `thinking`, `steps`) read directly from the live remote web session (`session_probe.js`).
  - **Recent Active Conversations (Top 5)**: Prioritizes `Running` and `Waiting` sessions ahead of recent idle threads with workspace & relative-time metadata; tap any row for instant in-app SPA route switching (with cache-preserving URL fallback).
  - **Quick Controls**: **Devices List**, **Back**, **Sync/Reload**, **中文 / EN**, **Desktop / Mobile UA**, **Settings**, and **Clear Cache** (preserving login cookies).
- **Native System Integration**: Supports Android file picker uploads (`PromptDelegate`), direct attachment downloads to the system **Downloads** folder (`onExternalResponse`), Web Notifications forwarding, keep-screen-on toggle, and `https://antigravity.google.com/*` deep links.
- **Security Hardening**: Enforces HTTPS by default (allowing cleartext only on `127.0.0.1` / `localhost`), disables cloud/ADB backup of session cookies (`allowBackup="false"`), and sanitizes external `intent://` handoffs.

### 4. Speed, Caching, Background Keep-Alive & Recovery
- **Immutable Versioned Asset Cache (`200` & `304` Rewrites)**: Bundles a `webRequest.onHeadersReceived` cache policy (`perf_cache.js`) that marks semver-versioned static assets (`antigravity.static.usercontent.goog/web/<semver>/...`) on both `200` and `304` responses as `immutable` (`max-age=31536000`) and versioned HTML shells for 24h (`max-age=86400`), while passing through `Set-Cookie`, auth endpoints, and `antigravity.google.com` untouched.
- **512 MB Cache, Telemetry Blocker & Single-Process Gecko Tuning**: Applies `geckoview-perf-config.yaml` at runtime initialization to enable SpiderMonkey JS bytecode caching, a `512 MB` disk cache (with `128 MB` max entry size for large bundles), `preload_chunk_count`, RCWN opt-out, `64 MB` memory cache, higher HTTP/2 concurrency, `0ms` initial paint delay, single-content-process execution (`fission.autostart: false`, `dom.ipc.processPrelaunch.enabled: false`, `dom.ipc.processCount: 1`), and HTTP/3 opt-out while keeping IPv6 intact. A lightweight `webRequest.onBeforeRequest` blocker suppresses non-critical telemetry endpoints (`csp.withgoogle.com`, `play.google.com/log`, and Antigravity `cspreport` / `web-reports`) without touching `/r/...`, `batchexecute`, auth, or workspace assets.
- **Instant Cached Snapshot Hydration & Parallel Origin Pre-Warming**: Persists the latest live context telemetry & top-5 recent conversations locally (up to 32 KB) so the floating handle and BottomSheet hydrate instantly on cold start before live RPCs settle; pre-warms `GeckoSession` on startup for your last remote machine (`/r/...`, excluding transient `?p=onboarding` / `login` redirects), injects `document_start` `<link rel="preconnect">` hints, and fires parallel non-blocking connection warmups to `antigravity.google.com`, `antigravity.static.usercontent.goog`, and `www.gstatic.com`.
- **Background Warm Keep-Alive & 45s HTTP/2 Heartbeat (`后台常驻秒开`)**: Enabled by default via an optional foreground service (`KeepAliveService`) with a silent low-priority notification and a one-tap **Stop Keep-Alive (`停止保活`)** action, paired with a `45s` HTTP/2 keep-alive heartbeat (`KEEP_ALIVE_HEARTBEAT`) to keep TLS/HTTP connections warm while active and online.
- **Network Switch, Instance Timeout & Error Fallback**: Listens to Android `ConnectivityManager.NetworkCallback` to soft-wake, re-warm origins, and recover after Wi-Fi/5G/VPN switches; surfaces a non-blocking quick-reconnect banner if an outer instance handshake exceeds `18s`, shows a localized Chinese fallback screen on network/proxy/SSL errors (`onLoadError`), and protects `onCrash`/`onKill` recovery with a 3-in-30s circuit breaker.
- **Foreground Wake & Precision Stall Detector**: Keeps the primary session at `PRIORITY_HIGH`, dispatches `online` / `focus` / `visibilitychange` on return from background, and watches only the inner workspace iframe (`4.5s–6.5s` adaptive window) while a task is actively running (`Working` / `执行中`). Cancels immediately on user interaction or route changes; if genuinely stalled without an unsent draft, re-syncs without bypassing fresh static caches.

---

## Architecture

```mermaid
flowchart LR
    UI["MainActivity + BottomSheet<br/>(Kotlin / Material 3)"] -->|Native Messaging<br/>ag_remote_i18n| BG["background.js<br/>(WebExtension MV2)"]
    UI -->|Hosts| GV["GeckoView 160<br/>Persistent Profile"]
    BG -->|CONFIG_UPDATE / APP_RESUMED| CS["content.js + translator.js<br/>(all_frames: true)"]
    CS -->|STATS / STREAM_STALLED| BG
    GV -->|Renders| OUTER["antigravity.google.com"]
    OUTER -->|Embeds| IFRAME["antigravity.static.usercontent.goog<br/>(Remote Chat & Controls)"]
    CS -.->|Non-destructive UI i18n & CSS| OUTER
    CS -.->|Non-destructive UI i18n & CSS| IFRAME
```

---

## Quick Start

### Option A: Install Prebuilt APK (Recommended)
1. Download `antigravity-remote-android-v1.3.0-arm64-v8a-debug.apk` from [**GitHub Releases**](https://github.com/schau0826-crypto/antigravity-remote-android/releases) and install it on your Android phone (Android 8.0+, `arm64-v8a`).
2. On your computer, enable Antigravity Remote Control (and enable **Keep computer awake** if monitoring long tasks):
   - **Desktop App**: Open **Antigravity Desktop** → **Settings** → enable **Remote Control**, or
   - **CLI**: Run:
     ```bash
     agy remote-control start
     ```
3. Ensure your phone can reach `antigravity.google.com` and `accounts.google.com`, open **Antigravity 远程**, and sign in with your Google account once.
   - **Low-Latency Proxy Tip**: If you use a proxy/VPN, route `antigravity.google.com`, `*.usercontent.goog`, `www.gstatic.com`, and `accounts.google.com` through the same low-latency node/rule group for faster initial TLS handshakes and static bundle loading.
   - **Battery Optimization**: On MIUI / HyperOS / ColorOS phones, set battery saver to **No restrictions (无限制)** for both **Antigravity 远程** and your VPN app so background/lockscreen doesn't tear down active TCP sockets (you can also toggle **后台常驻秒开** in Settings or tap **停止保活** directly from the status bar notification).

### Customizing Translations (No Rebuild Required)
Tap the **right-edge floating handle** → **更多设置 (Settings)** → **自定义汉化词典 (Custom Dictionary JSON)** and enter any key-value overrides:

```json
{
  "Remote Control": "远程控制",
  "Allow in sandbox": "允许在沙盒中运行"
}
```

Save to apply live across all open frames.

---

## Build & Test from Source

### Prerequisites
- **JDK 17 or 21** (e.g., Android Studio embedded JBR)
- **Android SDK** (`compileSdk 36`, `targetSdk 35`, `minSdk 26`)
- **Node.js 18+** (for WebExtension JS unit tests)

### 1. Configure Local SDK Path
Create `local.properties` in the project root (gitignored by default):

```properties
sdk.dir=/path/to/your/Android/sdk
```

### 2. Run Tests & Build APK

```bash
# Run WebExtension JS unit tests
node --test tests/i18n.test.mjs

# Run Android JVM unit tests & build arm64-v8a Debug APK
./gradlew testDebugUnitTest assembleDebug

# Build R8-minified Release APK (configure local keystore.properties or AG_KEYSTORE_* env vars to sign)
./gradlew assembleRelease

# Build a universal multi-ABI APK (larger size)
./gradlew -Puniversal=true assembleDebug

# Install directly over ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 3. Optional Release Signing (`keystore.properties`)
Keep your signing credentials outside Git by creating a root `keystore.properties` (gitignored) or passing `AG_KEYSTORE_PATH`, `AG_KEYSTORE_PASSWORD`, `AG_KEY_ALIAS`, and `AG_KEY_PASSWORD`:

```properties
storeFile=/path/to/release.keystore
storePassword=your-store-password
keyAlias=your-alias
keyPassword=your-key-password
```

---

## Disclaimer & License

- **Unofficial Project**: This is an independent community wrapper and is not affiliated with, endorsed by, or maintained by Google or Mozilla. Please comply with applicable Terms of Service.
- **License**: Released under the [MIT License](LICENSE).
