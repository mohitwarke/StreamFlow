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

- **Current Phase**: **Phase 3 — Website Management / Shared Data Layer (Complete & Verified)**; ready for **Phase 4 — Browser Integration (TV-Hardened WebView Core)**.
- **Locked Product & Architecture Decisions**:
  - **Single Universal APK**: One APK supports both Android TV and smartphones via runtime `DeviceFormFactor` detection (`UiModeManager` + `FEATURE_LEANBACK`).
  - **Cursor-Free TV Navigation**: Netflix/Prime-style D-pad navigation on native screens and JS Spatial Navigation (focus ring + `MutationObserver` for SPAs, **no visible mouse cursor**) inside WebView pages, plus TV remote media-key forwarding.
  - **Video Player**: Website's own HTML5 `<video>` player expanded to native fullscreen via `WebChromeClient.onShowCustomView` (no custom video extraction / no ExoPlayer in MVP).
  - **Representative Test Site**: `https://cinejoy.pk/` (inspected and confirmed to be a SvelteKit SPA using ES modules, client-side routing, and `/service-worker.js` — requires `doUpdateVisitedHistory` tracking and `MutationObserver` in Phase 4).
  - **Build Toolchain**: Requires **JDK 17+** (verified with OpenJDK 21); APK targets `minSdk = 28` (Android 9) and `compileSdk = 35`.
- **Completed**:
  - **Phase 1 — Foundation**: Gradle 8.9 wrapper, version catalog, universal `AndroidManifest.xml`, `DeviceFormFactor.kt`, `StreamFlowTheme.kt`, `StreamFlowDestination.kt`, `MobileAppRoot.kt`, `MainActivity.kt`, app icon, `320x180` TV banner.
  - **Phase 2 — Android TV Native UI**: Coil Compose (`2.7.0`) bounded cache, `UrlValidator.kt`, models, and full Android TV UI (`TvAppRoot`, `TvHomeScreen`, `TvWebsitesScreen`, `TvFavoritesScreen`, `TvHistoryScreen`, `TvSettingsScreen`, `TvWebsiteDialog`, `WebsiteCard`) with `LazyColumn`/`LazyRow` and `focusRestorer()` D-pad navigation.
  - **Phase 3 — Website Management (Shared Data Layer)**:
    - Room database (`2.6.1` + KSP): `WebsiteEntity`, `HistoryEntity`, `WebsiteDao`, `HistoryDao`, `StreamFlowDatabase`.
    - DataStore Preferences (`1.1.1`): `PreferencesDataStore` persisting User-Agent mode (defaults to Desktop on TV / Mobile on smartphones), pop-up blocking, clear-cache-on-exit, and idempotent preload seeding (`PreloadedWebsites`, including `https://cinejoy.pk/`).
    - Repositories & Manual DI: `WebsiteRepository` / `LocalWebsiteRepository`, `PreferencesRepository` / `LocalPreferencesRepository`, `AppContainer` in `StreamFlowApp`.
    - Shared `StreamFlowViewModel` replacing `TvSampleStore` in `TvAppRoot`, plus live CookieManager/WebStorage clearing in Settings.
    - Verified with `./gradlew assembleDebug testDebugUnitTest` (`UrlValidatorTest` + `LocalWebsiteRepositoryTest`).
- **Next Implementation Milestone**: **Phase 4 — Browser Integration (TV-Hardened WebView Core)** (`BrowserEngine`, `WebViewEngine`, strict teardown on exit, collapsible TV overlay toolbar, Back-button hierarchy, cursor-free JS Spatial Navigation with `MutationObserver`, TV remote media-key forwarding, native fullscreen `onShowCustomView` + `configChanges`, `onRenderProcessGone` crash recovery, pop-up/`intent://` blocking).
