# StreamFlow — AGENTS.md

This file provides standing instructions for AI agents working on the StreamFlow repository. It must be kept up to date as the project evolves.

## Project Overview

StreamFlow is a lightweight, universal streaming website browser for Android TV (primary) and Android smartphones (secondary). It is NOT a video-hosting platform or content aggregator. It opens third-party streaming websites inside an Android WebView within a native StreamFlow shell.

- Main testing device: Hisense A71F (Android 9 Pie, API 28, 2 GB RAM)
- Packaging: Single universal APK supporting both Android TV and Android smartphones via runtime `DeviceFormFactor` detection
- Application ID: `com.streamflow.app`
- Language: Kotlin
- UI: Jetpack Compose (`androidx.tv:tv-material` + standard Compose `LazyRow`/`LazyColumn` on TV; Material 3 on mobile)
- Browser engine: Android WebView (initial), with a `BrowserEngine` abstraction for future alternatives
- TV WebView interaction: Hybrid navigation — cursor-free Smart D-pad navigation by default + on-demand native Pointer Mode (`dispatchTouchEvent`, hidden by default) for Cloudflare verification, cross-origin iframes, and custom layouts + TV remote media-key forwarding
- Video player: Dual path — website's HTML5 player (native fullscreen via `onShowCustomView`) + optional in-app hardware `SurfaceView` **AndroidX Media3 / ExoPlayer** for detected non-DRM HLS/DASH/MP4 streams (with native Quality & Captions picker and live WebView Cookie/Referer forwarding), plus custom high-contrast External Player picker (VLC / MX / Nova)
- Database: Room
- Preferences: DataStore
- Architecture: MVVM with lightweight manual DI (`AppContainer`)
- Async: Kotlin Coroutines and Flow
- Build: Single `:app` Gradle module (Kotlin DSL + version catalog)

## Key Constraints (must be respected)

- One active WebView instance at a time; no background tabs, no preloading; fully destroy WebView when leaving Browser.
- Cursor-free default TV experience with optional on-demand Pointer Mode (hidden by default) strictly for cross-origin iframes / Cloudflare / custom layouts.
- Do not scrape or redistribute third-party website content.
- Do not bypass DRM, authentication, subscriptions, or access controls.
- Preserve Android 9 (API 28) compatibility.
- Prioritize the Hisense A71F's 2 GB RAM constraint and Mali-470 MP GPU.
- Handle `WebViewClient.onRenderProcessGone`, `onShowCustomView` fullscreen video, and pop-up/`intent://` redirect blocking.
- Do not implement multiple tabs, user accounts, cloud sync, backend services, custom Chromium engine, AI recommendations, or complex analytics in the MVP.

## Repository Structure

```
StreamFlow/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/streamflow/app/
│       │   ├── MainActivity.kt
│       │   ├── StreamFlowApp.kt
│       │   ├── core/
│       │   │   ├── common/      (DeviceFormFactor, AppContainer, UrlValidator, VideoSourceUrlBuilder)
│       │   │   ├── database/
│       │   │   ├── datastore/
│       │   │   └── navigation/
│       │   ├── data/
│       │   │   ├── model/
│       │   │   ├── local/
│       │   │   └── repository/
│       │   ├── feature/
│       │   │   ├── home/
│       │   │   ├── websites/
│       │   │   ├── favorites/
│       │   │   ├── history/
│       │   │   └── settings/
│       │   ├── browser/
│       │   │   ├── BrowserEngine.kt
│       │   │   ├── WebViewEngine.kt
│       │   │   ├── BrowserController.kt
│       │   │   ├── BrowserSession.kt
│       │   │   ├── BrowserScreen.kt
│       │   │   └── BrowserState.kt
│       │   └── ui/
│       │       ├── tv/
│       │       ├── mobile/
│       │       ├── components/
│       │       └── theme/
│       └── res/
├── docs/
│   ├── PROJECT_PLAN.md
│   ├── ARCHITECTURE.md
│   ├── DEVELOPMENT_SETUP.md
│   └── TESTING_STRATEGY.md
├── gradle/
│   └── libs.versions.toml
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── AGENTS.md        (this file — keep updated)
└── Plan.md          (project plan — keep updated)
```

## Standing Rules for Agents

1. **Planning first**: Do not implement the entire application at once. Work incrementally, one milestone at a time.
2. **Verify before changing**: Inspect the workspace, environment, and existing files before making changes.
3. **No unrelated fixes**: Do not fix pre-existing issues unrelated to the current request.
4. **Update documentation**: When changes affect architecture, setup, or planning, update `AGENTS.md`, `Plan.md`, and relevant `docs/` files.
5. **Windows paths**: Use backslash (`\`) separators for Windows file paths.
6. **No secrets**: Never commit credentials or secrets into source code.
7. **Testing**: Build and verify after each implementation milestone. Add focused tests for new behavior.
8. **Git commits**: Never include `Co-authored-by` or AI attribution trailers in commit messages.
9. **Proactive bug audit & APK version**: Before finishing any milestone, proactively audit new and affected code (plus Android Lint) for layout, focus, lifecycle, memory, and edge-case bugs, fix them, rebuild `app-debug.apk`, and always report the current `versionName` and `versionCode`.

## Files to Keep Updated

- `AGENTS.md` — this file; update when project structure, constraints, or stack change.
- `Plan.md` — high-level project plan and roadmap; update when milestones or scope change.
- `docs/` — detailed planning documents (PROJECT_PLAN.md, ARCHITECTURE.md, DEVELOPMENT_SETUP.md, TESTING_STRATEGY.md).

## Current Phase & Handoff (New Machine / Next Session)

- **Current Phase**: **Plan 2 M1–M9 Complete — Native TMDB Discover Diagnostics & Verified Open Cinema (`v0.10.1`, `versionCode = 18`)** — Added TMDB v3 + v4 Bearer token support and visible Discover error banner (surfaces HTTP 401 or ISP DNS blocks on `api.themoviedb.org`), replaced dead 403 Open Cinema URLs with verified 200 OK multi-audio/multi-subtitle adaptive HLS streams, 8 unit test suites (23 tests), Android Lint (0 errors), and signed `4.9 MB` universal release APK. Ready for final `v1.0.0` Hisense A71F sign-off.\n- **Added VIDsrc (`vidsrc.mov`) & SuperEmbed (`multiembed.mov`) as WebView-native player sources** — Registered both as preloaded websites (`site-vidsrc`, `site-superembed`) with `ORIGINAL_WEB` render mode and desktop User-Agent. Added `VideoSourceUrlBuilder` (`core/common/`) to construct embed URLs from IMDB/TMDB IDs with optional subtitle injection. Embed URLs are routed to `BrowserScreen` (WebView) instead of ExoPlayer, since both services expose iframe-only players (no direct stream URLs). No API keys required; no scraping; no DRM bypass.
- **Locked Product & Architecture Decisions**:
  - **Single Universal APK**: One APK supports both Android TV and smartphones via runtime `DeviceFormFactor` detection (`UiModeManager` + `FEATURE_LEANBACK`).
  - **Cursor-Free TV Navigation**: Netflix/Prime-style D-pad navigation on native screens and JS Spatial Navigation (focus ring + `MutationObserver` for SPAs, **no visible mouse cursor**) inside WebView pages, plus TV remote media-key forwarding.
  - **Video Player**: Website's own HTML5 `<video>` player expanded to native fullscreen via `WebChromeClient.onShowCustomView` (no custom video extraction / no ExoPlayer in MVP).
  - **Representative Test Site**: `https://cinejoy.pk/` (inspected and confirmed to be a SvelteKit SPA using ES modules, client-side routing, and `/service-worker.js` — tracked via `doUpdateVisitedHistory` and `MutationObserver`).
  - **Build Toolchain**: Requires **JDK 17+** (verified with OpenJDK 21); APK targets `minSdk = 28` (Android 9) and `compileSdk = 35`.
- **Completed**:
  - **Phase 1–5**: Full universal Android TV + Smartphone app (Gradle 8.9, Coil bounded cache, Room + DataStore, `StreamFlowViewModel`, TV & Mobile Material 3 UI, `WebViewEngine` with spatial D-pad navigation, fullscreen video, crash recovery, and pop-up/`intent://` blocking).
  - **Phase 6 — Testing & Optimization (`v0.3.0`, `versionCode = 3`)**:
    - `WebViewDiagnostics.kt`: Reports installed Android System WebView version in TV and Smartphone Settings (flagging versions older than Chrome 90 for Android 9 TVs).
    - History deduplication by URL in `HistoryDao` / `LocalWebsiteRepository`.
    - WebView security hardening (`allowFileAccess = false`, `allowContentAccess = false`, `setGeolocationEnabled(false)`) and TV search `<input>`/`<textarea>` IME focus activation.
    - Expanded JVM unit test suite (`UrlValidatorTest`, `LocalWebsiteRepositoryTest`, `BrowserPolicyTest`, `StreamFlowViewModelTest`).
    - Verified `lintDebug`, `lintVitalRelease`, `testDebugUnitTest`, `assembleDebug`, and R8-shrunk `assembleRelease` (**3.1 MB** universal APK).
- **Pending Hardware Validation & Next Milestone**:
  - Sideload `v0.3.0` (`app-debug.apk` or signed release APK) on Android TV Emulator / Hisense A71F and run the `docs/TESTING_STRATEGY.md` checklist (`cinejoy.pk` playback, `adb shell dumpsys meminfo com.streamflow.app`).
  - **Phase 7 — Release Preparation**: Release signing configuration, upgrade test, and final `v1.0.0` signed universal APK.
