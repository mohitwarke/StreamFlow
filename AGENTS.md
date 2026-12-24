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
- TV WebView interaction: Cursor-free spatial D-pad navigation (focus ring, no visible cursor) + TV remote media-key forwarding
- Video player: Website's own HTML5 web player expanded to native fullscreen (`onShowCustomView`); no custom video extraction
- Database: Room
- Preferences: DataStore
- Architecture: MVVM with lightweight manual DI (`AppContainer`)
- Async: Kotlin Coroutines and Flow
- Build: Single `:app` Gradle module (Kotlin DSL + version catalog)

## Key Constraints (must be respected)

- One active WebView instance at a time; no background tabs, no preloading; fully destroy WebView when leaving Browser.
- Cursor-free TV experience (no visible mouse cursor); adapt D-pad navigation smoothly on both native UI and WebView pages.
- Do not scrape, extract, or redistribute third-party website content.
- Do not bypass DRM, authentication, subscriptions, or access controls.
- Preserve Android 9 (API 28) compatibility.
- Prioritize the Hisense A71F's 2 GB RAM constraint and Mali-470 MP GPU.
- Handle `WebViewClient.onRenderProcessGone`, `onShowCustomView` fullscreen video, and pop-up/`intent://` redirect blocking.
- Do not implement multiple tabs, user accounts, cloud sync, backend services, custom Chromium engine, custom video extraction, AI recommendations, or complex analytics in the MVP.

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
│       │   │   ├── common/      (DeviceFormFactor, AppContainer, UrlValidator)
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

## Files to Keep Updated

- `AGENTS.md` — this file; update when project structure, constraints, or stack change.
- `Plan.md` — high-level project plan and roadmap; update when milestones or scope change.
- `docs/` — detailed planning documents (PROJECT_PLAN.md, ARCHITECTURE.md, DEVELOPMENT_SETUP.md, TESTING_STRATEGY.md).

## Current Phase & Handoff (New Machine / Next Session)

- **Current Phase**: **Phase 4 — Browser Integration / TV-Hardened WebView Core (Complete & Verified — `v0.1-tv`)**; ready for **Phase 5 — Smartphone UI Adaptation (Universal APK Completion)**.
- **Locked Product & Architecture Decisions**:
  - **Single Universal APK**: One APK supports both Android TV and smartphones via runtime `DeviceFormFactor` detection (`UiModeManager` + `FEATURE_LEANBACK`).
  - **Cursor-Free TV Navigation**: Netflix/Prime-style D-pad navigation on native screens and JS Spatial Navigation (focus ring + `MutationObserver` for SPAs, **no visible mouse cursor**) inside WebView pages, plus TV remote media-key forwarding.
  - **Video Player**: Website's own HTML5 `<video>` player expanded to native fullscreen via `WebChromeClient.onShowCustomView` (no custom video extraction / no ExoPlayer in MVP).
  - **Representative Test Site**: `https://cinejoy.pk/` (inspected and confirmed to be a SvelteKit SPA using ES modules, client-side routing, and `/service-worker.js` — tracked via `doUpdateVisitedHistory` and `MutationObserver`).
  - **Build Toolchain**: Requires **JDK 17+** (verified with OpenJDK 21); APK targets `minSdk = 28` (Android 9) and `compileSdk = 35`.
- **Completed**:
  - **Phase 1 — Foundation**: Gradle 8.9 wrapper, version catalog, universal `AndroidManifest.xml`, `DeviceFormFactor.kt`, `StreamFlowTheme.kt`, `StreamFlowDestination.kt`, `MobileAppRoot.kt`, `MainActivity.kt`, app icon, `320x180` TV banner.
  - **Phase 2 — Android TV Native UI**: Coil Compose (`2.7.0`) bounded cache, `UrlValidator.kt`, models, and full Android TV UI (`TvAppRoot`, `TvHomeScreen`, `TvWebsitesScreen`, `TvFavoritesScreen`, `TvHistoryScreen`, `TvSettingsScreen`, `TvWebsiteDialog`, `WebsiteCard`) with `LazyColumn`/`LazyRow` and `focusRestorer()` D-pad navigation.
  - **Phase 3 — Website Management (Shared Data Layer)**: Room (`2.6.1` + KSP), DataStore Preferences (`1.1.1`), `PreloadedWebsites` (including `https://cinejoy.pk/`), `WebsiteRepository`, `PreferencesRepository`, `AppContainer`, `StreamFlowViewModel`, and `LocalWebsiteRepositoryTest`.
  - **Phase 4 — Browser Integration (TV-Hardened WebView Core)**:
    - `BrowserState.kt`, `BrowserEngine.kt`, `BrowserPolicy.kt` (HTTP/HTTPS allowlist, Desktop/Mobile UA, HTTPS-only `RESOURCE_PROTECTED_MEDIA_ID`), and `BrowserPolicyTest.kt`.
    - `TvSpatialNavigationScript.kt`: cursor-free focus-ring spatial navigator with debounced `MutationObserver` for SPAs and HTML5 `<video>` media-key controls.
    - `FullscreenVideoController.kt` wired into `MainActivity`'s dedicated native fullscreen `FrameLayout` slot with system bar hiding and `FLAG_KEEP_SCREEN_ON`.
    - `WebViewEngine.kt`: single hardware-accelerated WebView, persistent cookies, pop-up/`intent://` blocking, `doUpdateVisitedHistory` SPA tracking, `onRenderProcessGone` crash recovery, and strict teardown on exit.
    - `BrowserScreen.kt` integrated into `TvAppRoot`: collapsible TV overlay toolbar, thin progress bar, predictable Back hierarchy (`Fullscreen -> Toolbar -> WebView Back -> Home`), D-pad spatial navigation + remote media-key forwarding, and crash/error recovery UI.
- **Next Implementation Milestone**: **Phase 5 — Smartphone UI Adaptation (Universal APK Completion)** (Material 3 smartphone Home/Websites/Favorites/History/Settings screens reusing `StreamFlowViewModel`, touch-friendly Add/Edit dialogs, compact touch browser toolbar in `BrowserScreen`, portrait/landscape support, and Mobile User-Agent default).
