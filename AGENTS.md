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

## Files to Keep Updated

- `AGENTS.md` — this file; update when project structure, constraints, or stack change.
- `Plan.md` — high-level project plan and roadmap; update when milestones or scope change.
- `docs/` — detailed planning documents (PROJECT_PLAN.md, ARCHITECTURE.md, DEVELOPMENT_SETUP.md, TESTING_STRATEGY.md).

## Current Phase & Handoff (New Machine / Next Session)

- **Current Phase**: Phase 1 — Environment and Project Foundation (**scaffolded, pending first build**).
- **Locked Product & Architecture Decisions**:
  - **Single Universal APK**: One APK supports both Android TV and smartphones via runtime `DeviceFormFactor` detection (`UiModeManager` + `FEATURE_LEANBACK`).
  - **Cursor-Free TV Navigation**: Netflix/Prime-style D-pad navigation on native screens and JS Spatial Navigation (focus ring + `MutationObserver` for SPAs, **no visible mouse cursor**) inside WebView pages, plus TV remote media-key forwarding.
  - **Video Player**: Website's own HTML5 `<video>` player expanded to native fullscreen via `WebChromeClient.onShowCustomView` (no custom video extraction / no ExoPlayer in MVP).
  - **Representative Test Site**: `https://cinejoy.pk/` (inspected and confirmed to be a SvelteKit SPA using ES modules, client-side routing, and `/service-worker.js` — requires `doUpdateVisitedHistory` tracking and `MutationObserver` in Phase 4).
  - **Build Toolchain**: Requires **JDK 17** minimum (Java 8 will **not** work with AGP 8.7.3); APK still targets `minSdk = 28` (Android 9).
- **Already Completed**:
  - Planning docs created: `docs/PROJECT_PLAN.md`, `docs/ARCHITECTURE.md`, `docs/DEVELOPMENT_SETUP.md`, `docs/TESTING_STRATEGY.md`.
  - Phase 1 single `:app` project scaffolded: Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`), `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.9), universal `AndroidManifest.xml`, `DeviceFormFactor.kt`, `StreamFlowTheme.kt`, `StreamFlowDestination.kt`, `TvAppRoot.kt`, `MobileAppRoot.kt`, `StreamFlowApp.kt`, `MainActivity.kt`, app icon, and `320x180` TV banner.
- **Pending to Finish Phase 1 on New Machine**:
  1. Ensure **JDK 17** and **Android SDK (API 35)** are installed and `local.properties` points to `sdk.dir`.
  2. Generate the Gradle wrapper executables (`gradlew`, `gradlew.bat`, `gradle-wrapper.jar`) via `gradle wrapper --gradle-version 8.9` or by opening the project once in Android Studio.
  3. Run `.\gradlew.bat assembleDebug` and verify launch on an Android TV Emulator (and Phone Emulator).
- **Next Implementation Milestone**: **Phase 2 — Android TV Native UI** (Home carousels: Recently Visited, Favorites, Streaming, +Add Website card; branded dark cards + Coil favicons; TV Add/Edit Website dialog; Settings screen; deterministic D-pad focus restoration).
