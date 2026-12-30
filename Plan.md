# Project: StreamFlow — Android TV & Smartphone Streaming Browser

Act as a senior Android engineer, Kotlin developer and mobile application architect.

I want to build a production-quality Android application called **StreamFlow** from scratch.

Your responsibility is to plan the architecture, establish the development roadmap, identify dependencies and risks, and eventually help implement the application incrementally.

**Inspect the workspace and development environment before making changes, verify decisions that need verification, and implement the requested work directly.**

---

# 1. Product Vision

StreamFlow is a lightweight, universal streaming website browser designed primarily for Android TV, with support for Android smartphones.

It is NOT a video-hosting platform, Netflix clone or content aggregation service.

Its purpose is to provide a centralized interface from which users can open multiple streaming websites, browse their original catalogues and watch supported content without unnecessarily leaving StreamFlow.

Users should be able to:
- Browse multiple preloaded streaming websites.
- Add their own custom websites using URLs.
- Browse movies and TV series through the websites themselves.
- Open websites within StreamFlow.
- Navigate using an Android TV remote or smartphone touchscreen.
- Save favorite websites.
- Access recently visited websites.
- Manage websites and browsing preferences.

Movies and TV series should be grouped under one main category called **Streaming**.

The original third-party website should remain responsible for its own content, layout, catalogue and video playback.

Respect applicable laws and third-party website terms.

Do not bypass DRM, authentication, subscription restrictions or other access controls.

# 2. Target Devices and Development Environment

## Primary target: Hisense Android TV

Our main testing device is:

- Model: Hisense A71F
- Display: 43-inch / 108 cm
- Operating system: Android 9 Pie (API 28)
- RAM: 2 GB
- Internal storage: 16 GB
- Usable internal storage: approximately 8 GB
- GPU: Mali-470 MP

This is a relatively resource-constrained Android TV.

Performance on this device is a major priority.

## Secondary target: Android smartphones (Single Universal APK)

The application must support both Android TV and Android smartphones in a **single universal APK** that automatically detects the device form factor at runtime (`UiModeManager` `UI_MODE_TYPE_TELEVISION` + `PackageManager.FEATURE_LEANBACK`) and adapts its UI accordingly:

- Manifest declares both `android.hardware.touchscreen` (`required="false"`) and `android.software.leanback` (`required="false"`).
- `MainActivity` registers both `CATEGORY_LAUNCHER` (smartphones) and `CATEGORY_LEANBACK_LAUNCHER` (Android TV), with both an app icon and a `320x180` TV banner.
- TV and smartphone experiences share 100% of `core/`, `data/`, `browser/`, and ViewModels, while switching between `ui/tv/` and `ui/mobile/` at runtime with zero unused-UI RAM overhead.

## Development environment

- Operating system: Windows
- Code editor: Visual Studio Code
- Development approach: Kotlin and native Android development
- Developer PC RAM: 16 GB
- Project status: New project; no existing application code.
- Testing: Android Emulator and Android TV Emulator on PC first.
- Final hardware validation: Hisense A71F.

Do not require a physical TV connection or ADB during normal development.

Use emulators for initial development and reserve real-device testing for final compatibility and performance validation.

# 3. Technology Stack

Evaluate and use the following technologies:

| Area | Preferred technology |
|---|---|
| Programming language | Kotlin |
| Native UI | Jetpack Compose |
| TV UI | Compose for TV / compatible Compose TV components |
| Smartphone UI | Material 3 |
| Browser engine | Android WebView |
| Database | Room |
| Preferences | DataStore |
| Architecture | MVVM |
| Async operations | Kotlin Coroutines and Flow |
| Navigation | Jetpack Navigation or an appropriate Compose navigation solution |
| Build system | Gradle Kotlin DSL |
| Dependency management | Gradle version catalog |

Use stable, mutually compatible dependency versions.

Verify current official Android documentation and compatibility before selecting versions. Do not blindly use outdated tutorials or deprecated APIs.

Avoid unnecessary libraries.

Start with a single Android application module and organize the source code into logical feature and core packages. Only introduce additional Gradle modules when there is a clear benefit.

# 4. Browser Architecture

This is one of the most important parts of StreamFlow.

I want StreamFlow to own its native navigation experience and browser interface while retaining the original website's content and functionality.

Use the following initial approach:

- Android WebView as the initial browser engine.
- A dedicated Browser Core layer.
- A browser engine abstraction so alternative engines can be evaluated in the future.
- Only one active browser session/WebView at a time.
- No background tabs.
- No unnecessary website preloading.
- No multiple simultaneous browser instances.

Suggested architecture:

StreamFlow
|
|-- Native UI
|   |-- Android TV
|   |-- Android Smartphone
|
|-- Shared Application Core
|   |-- Navigation
|   |-- Website Manager
|   |-- Favorites
|   |-- Browsing History
|   |-- Settings
|
|-- Browser Core
|   |-- BrowserEngine interface
|   |-- BrowserSession
|   |-- BrowserController
|   |-- BrowserNavigation
|   |-- Cookie Management
|   |-- Media Handling
|   |-- Loading and Error Handling
|
|-- Browser Implementations
    |-- Android WebView (initial)
    |-- GeckoView (future experimental alternative)

WebView is the current browser engine; alternative engines may be evaluated when justified.

Keep the engine abstraction simple and avoid abstraction layers that add unnecessary complexity or memory consumption.

## Browser functionality

Implement:

1. Open a website inside StreamFlow.
2. Back navigation.
3. Forward navigation.
4. Reload.
5. Home navigation.
6. Loading indicator.
7. Website loading error handling and `onRenderProcessGone` renderer crash recovery.
8. Persistent cookies and website sessions where supported.
9. Native fullscreen video support via `WebChromeClient.onShowCustomView` (dedicated native `FrameLayout` overlay + `android:configChanges` so WebView is never recreated during fullscreen/orientation changes).
10. **Cursor-free TV D-pad navigation**: Netflix/Prime-style spatial focus navigation inside WebView (lightweight JS spatial navigation helper with visible focus ring, `MutationObserver` for SPAs like `cinejoy.pk`, no visible mouse cursor) plus TV remote media-key forwarding (Play/Pause, Seek, Back to exit fullscreen).
11. Pop-up (`window.open` / `target="_blank"`) and `intent://` redirect blocking, plus form-factor-aware User-Agent defaults (Desktop on TV, Mobile on smartphone, user-overridable).
12. HTTPS-only `RESOURCE_PROTECTED_MEDIA_ID` handling for EME/DRM where device codecs support it (deny camera/mic/location by default).
13. Appropriate handling of keyboard input.
14. Browser history integration (tracking SPA route changes via `doUpdateVisitedHistory` as well as full page loads).
15. Strict WebView teardown (`about:blank`, `stopLoading`, `removeAllViews`, `destroy`) when returning to Home to keep RAM lean on 2 GB TVs.

Website playback uses the website's own built-in HTML5 web player inside StreamFlow's hardware-accelerated WebView (expanded to native fullscreen). Playback smoothness and compatibility depend on the website, device codecs, DRM support, and the device's Android System WebView version. Never promise universal playback compatibility.

StreamFlow may resolve authorized direct media streams through its source integrations and play them with Media3/ExoPlayer when available.

# 5. Application Screens

## A. Home Dashboard

Create a clean, modern and premium dark-themed dashboard.

Main sections:

- Streaming
- Favorites
- Recently Visited
- All Websites
- Add Website
- Settings

Display website cards with appropriate names, icons or logos.

Use lazy rendering for collections.

The TV interface must be optimized for a large screen, remote navigation and visible focus states.

## B. Website Library

Features:

- Display preloaded websites.
- Display user-added websites.
- Add custom website URLs.
- Edit website information.
- Remove websites.
- Mark/unmark favorites.
- Search/filter websites.

Perform URL validation and restrict supported website navigation to appropriate schemes such as HTTP and HTTPS. Do not allow arbitrary intent execution from untrusted web content.

## C. Browser Screen

The browser should preserve the original website design.

Surround the website with a minimal StreamFlow-native toolbar:
- **On TV**: Collapsible/auto-hiding overlay toolbar (revealed via Menu key, long-press Back, or D-pad Up at page top) so 16:9 content is maximized and no D-pad focus traps occur.
- **On Smartphone**: Compact touch-friendly top/bottom toolbar supporting portrait and landscape.

Toolbar controls:

- Back
- Forward
- Reload
- Home
- Favorite toggle (star current site)
- Thin loading progress bar

On TV, all controls and page interactions must remain **cursor-free** (D-pad spatial focus with visible focus ring, predictable Back hierarchy: Exit Fullscreen → Hide Toolbar → WebView Go Back → Return to Home).

Support fullscreen video with appropriate Android lifecycle and orientation handling.

## D. Settings

Include:

- Manage websites.
- Clear browsing history.
- Clear browser cache.
- Clear website data/cookies with user confirmation.
- Basic browser preferences.
- About StreamFlow.
- Application version.

Keep advanced settings minimal and discoverable.

# 6. UI and UX Requirements

The UI should look like a polished Android TV application, not a mobile application stretched across a TV screen.

Design principles:

- Dark theme.
- Clean typography.
- Large, readable text.
- High-contrast selected/focused states.
- Smooth but restrained animations.
- Large TV navigation targets.
- Minimal visual clutter.
- Consistent spacing.
- Responsive layouts for mobile and TV.

For Android TV:

- D-pad navigation must be reliable.
- Focus should be clearly visible.
- Initial focus should be assigned logically.
- Back button behavior must be predictable.
- No controls should require touch.
- Avoid small buttons and dense layouts.

For smartphones:

- Use conventional touch navigation.
- Support portrait and landscape layouts.
- Avoid duplicating the TV interface unnecessarily.

Do not redesign third-party website content inside the browser.

# 7. Performance and Memory Optimization

This is a critical requirement.

Our primary TV has only 2 GB RAM.

Design StreamFlow to minimize application overhead and avoid unnecessary background work.

Requirements:

- One active WebView instance.
- No background tabs.
- No automatic website preloading.
- Lazy loading for lists and images.
- Avoid heavy animation effects.
- Avoid unnecessary dependencies.
- Release browser resources when appropriate.
- Handle WebView renderer crashes.
- Handle memory pressure gracefully.
- Avoid retaining Activity or WebView references unnecessarily.
- Avoid unnecessary network requests.
- Keep application startup lightweight.
- Do not repeatedly recreate the browser session during ordinary UI recomposition.

Use lifecycle-aware resource management.

Explain any memory/performance trade-offs.

Do not claim that the application is lightweight simply because the native UI is small. Third-party websites can consume significant additional memory.

Establish measurable performance targets after the initial baseline is collected.

# 8. Project Structure (Single `:app` Module)

All application source code lives in a single `:app` Gradle module organized into clean Kotlin packages under `app/src/main/java/com/streamflow/app/`, using lightweight manual DI (`AppContainer` in `StreamFlowApp`):

StreamFlow/
|
|-- app/
|   |-- build.gradle.kts
|   |-- src/main/
|       |-- AndroidManifest.xml
|       |-- java/com/streamflow/app/
|       |   |-- MainActivity.kt
|       |   |-- StreamFlowApp.kt
|       |   |-- core/
|       |   |   |-- common/
|       |   |   |-- database/
|       |   |   |-- datastore/
|       |   |   |-- navigation/
|       |   |-- data/
|       |   |   |-- model/
|       |   |   |-- local/
|       |   |   |-- repository/
|       |   |-- feature/
|       |   |   |-- home/
|       |   |   |-- websites/
|       |   |   |-- favorites/
|       |   |   |-- history/
|       |   |   |-- settings/
|       |   |-- browser/
|       |   |   |-- BrowserEngine.kt
|       |   |   |-- WebViewEngine.kt
|       |   |   |-- BrowserController.kt
|       |   |   |-- BrowserSession.kt
|       |   |   |-- BrowserScreen.kt
|       |   |   |-- BrowserState.kt
|       |   |-- ui/
|       |       |-- tv/
|       |       |-- mobile/
|       |       |-- components/
|       |       |-- theme/
|       |-- res/
|
|-- docs/
|
|-- gradle/
|   |-- libs.versions.toml
|-- build.gradle.kts
|-- settings.gradle.kts
|-- gradle.properties

Maintain logical separation without introducing unnecessary complexity.

# 9. Development Roadmap (Single Universal APK, TV-First Execution)

Organize implementation into the following phases. The project produces a **single universal APK** from Phase 1, implementing and validating Android TV first before adding the Smartphone Material 3 UI layer on top of the shared core:

## Phase 1 — Environment and Project Foundation

- Inspect the Windows development environment (JDK, Android SDK, Gradle).
- Configure single `:app` Gradle Kotlin DSL project with version catalog.
- Configure Kotlin, Jetpack Compose, `androidx.tv:tv-material` (with standard Compose `LazyRow`/`LazyColumn`, avoiding deprecated `TvLazy*`), and Material 3.
- Set the application ID to `com.streamflow.app` and `minSdk = 28` (Android 9).
- Configure universal TV + Smartphone manifest (`touchscreen` and `leanback` `required="false"`, dual launcher filters, TV banner) and runtime `DeviceFormFactor` detection.
- Establish the dark theme and navigation foundation.
- Build and launch a minimal application.

Deliverable: A working universal StreamFlow APK that builds and launches on Android TV Emulator (and phone emulator).

## Phase 2 — Android TV Native UI

- Create Android TV dashboard (compact left navigation rail + horizontal carousels: Recently Visited, Favorites, Streaming, Add Website).
- Add website cards with dark branded letter-avatar fallbacks + Coil-cached favicons.
- Implement deterministic cursor-free D-pad focus and focus restoration.
- Add TV Add/Edit Website dialog (auto-prepend `https://`, quick suffix chips) and Settings screen.

Deliverable: Functional Android TV UI using sample website data.

## Phase 3 — Website Management (Shared Data Layer)

- Add website data models.
- Implement Room database with preloaded websites (including `https://cinejoy.pk/`, `https://vidsrc.mov/`, and `https://multiembed.mov/`).
- Allow custom website registration with strict HTTP/HTTPS URL validation.
- Implement website editing, removal, favorites, and browsing history.
- Persist user preferences using DataStore (User-Agent mode, pop-up blocking, clear cache/cookies/history).

Deliverable: Fully functional local website management wired to the TV UI.

### VIDsrc & SuperEmbed player sources

VIDsrc (`vidsrc.mov`) and SuperEmbed (`multiembed.mov`) are registered as preloaded websites (`site-vidsrc`, `site-superembed`) that open in the WebView browser. Both are iframe-only embed services — no API key required, no direct stream URLs exposed, so they are routed to WebView playback (not ExoPlayer). A `VideoSourceUrlBuilder` helper constructs embed URLs from IMDB/TMDB IDs with optional subtitle injection. No scraping or DRM bypass; the host site remains responsible for its own content, auth, and geo-restrictions.

**Seeding:** Preloaded seed version bumped from 3 to 4 in `WebsiteRepository` (`CURRENT_SEED_VERSION = 4`). Existing users who update the APK will automatically receive the two new sites on next launch via the `ensurePreloadedWebsites()` migration block (`currentVersion < 4`). Fresh installs seed all preloaded sites including VIDsrc and SuperEmbed.

## Phase 4 — Browser Integration (TV-Hardened WebView Core)

- Implement `BrowserEngine` interface and `WebViewEngine`.
- Integrate browser with Compose navigation and strict WebView teardown on exit.
- Implement collapsible TV overlay toolbar and Back-button hierarchy.
- Implement **cursor-free JS Spatial Navigation** (focus ring + `MutationObserver` for SPAs) and TV remote media-key forwarding.
- Implement native fullscreen video (`onShowCustomView` + `configChanges`), `onRenderProcessGone` crash recovery, pop-up/`intent://` blocking, and persistent cookies.

Deliverable: First fully usable Android TV APK (`v0.1-tv`) with integrated browser.

## Phase 5 — Smartphone UI Adaptation (Universal APK Completion)

- Implement touch-friendly Material 3 smartphone dashboard (bottom navigation, touch grid/list, portrait & landscape support).
- Implement compact touch browser toolbar and Mobile User-Agent default.
- Reuse 100% of `core/`, `data/`, `browser/`, and ViewModels.

Deliverable: Complete single universal APK supporting both Android TV and Android smartphones.

## Phase 6 — Testing, Optimization & Hisense A71F Validation

Test representative websites (including `https://cinejoy.pk/`) on emulators and on the actual Hisense A71F (Android 9, 2 GB RAM):

- Website loading, SPA navigation, cursor-free D-pad interaction, search/forms.
- HTML5 video playback smoothness, fullscreen playback, audio, media keys.
- Cookies/sessions, Back button behavior, renderer crashes, memory/RAM usage, long-session stability.

Fix device-specific issues before release.

Deliverable: A stable universal application with documented website compatibility and known limitations.

## Phase 7 — Release Preparation

- App icon and `320x180` TV banner.
- Release build configuration with R8 shrinking.
- Signed universal APK generation, version management, installation/upgrade testing, and documentation.

# 10. MVP Scope

The first release must contain:

- Android TV dashboard.
- Smartphone dashboard.
- Preloaded websites.
- Custom website support.
- Integrated browser.
- Back, Forward, Reload and Home.
- D-pad navigation.
- Fullscreen video support where compatible.
- Favorites.
- Browsing history.
- Persistent cookies.
- Settings.
- Loading and error handling.

Historical MVP exclusions (superseded by later phases; implement when needed):

- Multiple browser tabs.
- User accounts.
- Cloud synchronization.
- Backend services.
- Automatic movie metadata aggregation.
- Custom Chromium engine.
- Custom video extraction.
- AI recommendations.
- Complex analytics.

Keep the application local-first.

# 11. Engineering and Code Quality Standards

Follow these requirements throughout implementation:

1. Write clean, maintainable and modular Kotlin code.
2. Follow Android development best practices.
3. Use appropriate ViewModels and StateFlow.
4. Keep UI components separate from business logic.
5. Avoid God classes and oversized composables.
6. Use dependency injection only when justified.
7. Avoid unnecessary abstraction and overengineering.
8. Handle exceptions and lifecycle events properly.
9. Add meaningful comments where logic is non-obvious.
10. Use consistent naming conventions.
11. Avoid hardcoded configuration scattered throughout the application.
12. Keep secrets and credentials out of source code.
13. Add appropriate tests for critical functionality.
14. Build and verify after each implementation milestone.
15. Do not introduce deprecated Android APIs without a documented compatibility reason.

Prioritize Android 9 compatibility.

Use official documentation for platform-specific decisions.

# 12. Initial Planning Checklist (historical)

The initial planning stage covered the following:

1. Inspect the current VS Code workspace.
2. Confirm whether the workspace is empty.
3. Inspect the installed Java/JDK version.
4. Check Android SDK environment variables and installation.
5. Check the Gradle environment if available.
6. Identify required VS Code extensions.
7. Identify missing development tools.
8. Recommend compatible stable Gradle, Kotlin, Android Gradle Plugin and Compose versions.
9. Evaluate the Android TV and smartphone compatibility requirements.
10. Review the proposed project architecture.
11. Identify technical risks, especially WebView lifecycle management, Android TV navigation and memory constraints.
12. Create a detailed implementation plan.

Create these planning documents:

- docs/PROJECT_PLAN.md
- docs/ARCHITECTURE.md
- docs/DEVELOPMENT_SETUP.md
- docs/TESTING_STRATEGY.md

PROJECT_PLAN.md should include milestones, deliverables, dependencies and completion criteria.

ARCHITECTURE.md should include the application structure, component responsibilities and browser architecture.

DEVELOPMENT_SETUP.md should explain all required Windows and VS Code setup steps.

TESTING_STRATEGY.md should explain emulator testing and final Hisense A71F validation.

## Execution guidelines

- Explain significant environment or machine-configuration changes before making them.
- Prefer minimal dependencies.
- Verify API stability before adopting it.
- Assume not all streaming websites will support WebView playback.
- Confirm major product-scope changes with the user.
- Preserve Android 9 compatibility.
- Prioritize the Hisense A71F's limited hardware.
- Clearly document assumptions and unresolved decisions.

Once planning is complete, present:

1. Proposed architecture.
2. Final recommended tech stack and version compatibility.
3. Environment readiness report.
4. Project folder structure.
5. Development milestones.
6. Main technical risks and mitigations.
7. First implementation steps.

The goal is to build StreamFlow with a working and tested application at every milestone.

---

## Implementation Status

- **Plan 5 (uncommitted working tree on top of `v0.17.2`) — Faster, More Reliable Scrapers & Source Resolution**: Implemented typed provider outcomes, half-open/backoff provider health with neutral `Empty`, device-aware scraper/plugin pools, no timeout/empty retries, immediate priority publishing, strong-candidate auto-play with skip-to-fallback, preferred-source probe fast path, async cancellable HTTP with bounded caches/TTL/single-flight, striped TMDB/anime locks, tri-state probes, two-domain failover, bounded Hub/Debrid caches with progressive Debrid resolution and negative caching, plugin execution gate with typed timeout/busy/error outcomes, and persistent resolution sessions with bounded TTL cache. Added `NativeCatalogRepositoryResolutionTest`, `StremioAddonClientTest`, `PluginExecutionGateTest`, `PluginManagerOutcomeTest`, `TmdbCatalogClientTimeoutTest`, `ScraperHttpReliabilityTest`, and `TestHttpServer`. Incidental Hero/Search UI changes are included and should be committed separately. Verification: `testDebugUnitTest` passes 144 tests / 36 suites; `lintDebug` 0 errors / 30 warnings (pre-existing dependency/alignment/ModifierParameter notices); `assembleDebug` succeeds (`versionName = "0.17.2"`, `versionCode = 47`); release build and Hisense A71F validation pending.
- **v0.12.0 (`versionCode = 25`) — Native Cloud Scraper Suite (Phase 1)**: Added `integrations/scrapers/` framework plus 17 ported from providers wired into `SourceResolver` alongside Stremio addons; forwarded per-stream headers, language, and size into Media3 playback. Torrentio parser ported but disabled (P2P/debrid deferred). Unit tests cover registry order, candidate mapping, and failure isolation.
- **v0.13.0 (`versionCode = 26`) — Scraper Provider Management + Orchestration Parity (Phase 2)**: Added persisted per-provider Enable/Disable toggles in Sources Hub, priority-tier holdback (CNCVerse/HdHub), bounded second-attempt retries for empty providers, and last-resort gating (Torrentio slot disabled pending Debrid). Fixed Phase 1 audit issues (shared anime-check locking + late drop, hop-by-hop header sanitization, subtitle MIME detection, MovieBox null-safety).
- **v0.14.0 (`versionCode = 27`) — Debrid/Torrentio Playback (Scraper Phase 3)**: Added Real-Debrid, Premiumize, and Torbox API-key validation and direct-link resolution under `integrations/debrid/`; Debrid keys and preferred-provider selection persist in DataStore and are managed from Sources Hub. Torrentio remains an optional last-resort source that is gated on configured Debrid credentials, resolves top cached candidates in parallel with bounded caching, selects episode/movie files, and forwards MIME hints through `ResolvedStreamCandidate`/`PlaybackRequest`/Media3 for extensionless unrestricted links.
- **v0.15.0 (`versionCode = 28`) — QuickJS/CloudStream Plugin Engine + libmpv Playback (Scraper Phases 4 & 5)**: Added `integrations/plugins/` with plugin repository browsing, install/enable/remove, persisted `enabledPluginIds`/`pluginStateJson`, bounded parallel QuickJS and CloudStream plugin execution, and a Sources Hub plugin manager. Added dual-engine playback under `player/` (`NativePlaybackController`, `Media3PlaybackController`, `StreamFlowMpvView`, `MpvPlaybackController`) backed by `mpv-android-lib` and a bundled `cacert.pem`; Settings Hub cycles `PlayerEngine` (`AUTO` → `MEDIA3` → `MPV`), and `AUTO` falls back from Media3 to libmpv while preserving playback position.
- **v0.15.1 (`versionCode = 29`) — libmpv Removal / Media3-Only Playback Hardening**: Hardware testing showed the Media3-to-libmpv fallback crashed on the Hisense A71F. Removed `mpv-android-lib`, `MpvPlaybackController`, `StreamFlowMpvView`, `assets/cacert.pem`, and the `PlayerEngine` preference/UI. Kept `NativePlaybackController` as the small abstraction seam and `Media3PlaybackController` as the sole native engine; fatal Media3 errors use the existing error actions (Retry / Use Web Player / External App).
- **v0.15.2 (`versionCode = 30`) — Media3 External Handoff + Track Compatibility Warnings**: Added `PlayerTrackCompatibility` to detect selected AC3/EAC3/DTS/Dolby TrueHD/AC4 audio and ASS/SSA subtitles from Media3 track info, surfacing an in-player notice with an external-player action before playback fails. Unsupported-format errors now make **Open in VLC** primary when VLC (`org.videolan.vlc`) is installed, or **Choose External App** primary otherwise, with Retry / Use Web Player / Other App / Back to Site secondary. Moved the shared high-contrast external picker into `ui/components/ExternalPlayerPickerDialog.kt` and hosted it inside `NativeVideoPlayerScreen` so browser and direct playback share the same VLC/MX/Nova chooser and fallback behavior.
- **v0.15.3 (`versionCode = 31`) — Media3 FFmpeg Audio Extension**: Added `org.jellyfin.media3:media3-ffmpeg-decoder` wired via `DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON` in `Media3PlayerFactory.kt` so hardware decoders run first and FFmpeg handles AC3/EAC3/DTS/TrueHD/FLAC/Opus/Vorbis/ALAC in-app without re-adding a second player engine (`libmpv`). Updated `PlayerTrackCompatibility` to suppress legacy audio warnings when FFmpeg marks the track supported while keeping ASS/SSA subtitle warnings active.
- **v0.15.4 (`versionCode = 32`) — Media3 1.9.0 Alignment, API-Key UI Removal, Codebase Audit & Native-First UI Redesign**: Aligned `media3` to `1.9.0` and `org.jellyfin.media3:media3-ffmpeg-decoder` to `1.9.0+1`. Removed all TMDB API-key UI/manual entry (key is build-time `BuildConfig.TMDB_API_KEY` from gitignored `local.properties`; UI receives only `hasTmdbApiKey`) and hardened the Debrid key dialog (blank start, existing-key notice, Remove Key). Applied codebase-wide bug/lifecycle/performance audit fixes: destroy-guarded WebView callbacks, request-keyed BrowserScreen session state, guarded `LaunchedEffect`/`scope.launch` calls, null-safe URL/error handling, removed `runBlocking` from QuickJS runtime, and guarded catalog async loads. Redesigned navigation and Discover UI (`DISCOVER` first/start destination with Featured Spotlight, Continue Watching, Watchlist, clean search/filter pills, and subtle `"Metadata by TMDB"` footer; `Websites` second; `Sources` third; removed `Add Addon`, `Add M3U`, saved-source chips, `"TMDB Connected"` noise, and duplicated dialogs from Discover).
- **v0.15.5 (`versionCode = 33`) — Icon Polish & Netflix/Prime Discover Expansion**: Scaled down mobile `ic_launcher.png` mipmap icons (72% padded canvas, zero watermark), removed mobile top brand header (kept on TV rail & Details), expanded TMDB Discover to 12 curated categories loaded with bounded concurrency (`Semaphore(4)`), hid `"Adaptive Test Streams"` from the front Discover screen (still searchable), and added `FEATURED` pill + `Top Picks For You` suggestions row.
- **v0.15.6 (`versionCode = 34`) — Apple TV-Inspired UI Refresh & Performance Pass**: Applied a neutral dark palette (`#0A84FF` accent, white focus rings, `#FFD60A` favorite gold, `#FF453A` danger) across TV and mobile. Added `ui/components/TvFocus.kt` with `Modifier.tvFocusEffect` (GPU-only `graphicsLayer` scale + draw-phase focus ring, no relayout) and restyled `UniversalActionButton`/`UniversalIconButton`/`UniversalRepeatableIconButton`/`UniversalDialogRow` with white focused states. Replaced the TV left navigation rail with a top tab bar while keeping every destination and all NavHost callbacks; moved initial TV focus to the Discover hero. Redesigned Discover (full-bleed rounded hero with scrims + white "Watch & Details" pill, bold section headers, 2:3 poster cards with rating badges, stable keys, real-size Coil requests, next-8 poster preload, restyled Continue Watching/Watchlist/search/filter pills) while preserving TMDB search, filters, watchlist, continue watching, refresh, and attribution. Restyled Details hero/episode/source rows, TV websites/favorites/history/settings/dialogs, mobile bottom navigation/websites/settings/history/favorites, and Sources Hub headers. Removed every `SubcomposeAsyncImage` usage in favor of `AsyncImage` with layered fallbacks. Performance: increased Coil memory cache to 20 MB (low-RAM) / 40 MB and disk cache to 64 MB / 128 MB in `image_cache`, kept hardware-first Coil RGB565 trimming/crossfade off, and added `androidx.profileinstaller:1.4.1` for automatic Baseline Profile installation.
- **v0.15.7 (`versionCode = 35`) — Collapsible Sidebar, Stacked Horizontal Episodes & Auto-Source Failover**:
  - Added collapsible icon-only `64.dp` floating TV left sidebar (`TvFloatingSidebar`) expanding smoothly to `232.dp` over fixed-inset content (zero horizontal relayout), featuring live clock, white focused pills, and *Channels & Sites* quick links.
  - Refined Discover back to vertical 2:3 posters (artwork-only GPU focus scaling + ranked *Top Picks For You*), removed the Featured hero banner, and compacted the search bar + filter pills (`28.dp`) into a single slim header.
  - Stacked Details so horizontal 16:9 *Episodes* cards (`EpisodeCard`) appear directly above *Sources*, added `@Immutable` stability to UI models, and added loading spinners on Play / Episode cards that wait for server resolution + pre-flight HTTP reachability checks (`SourceHealthProbe`).
  - Added unified Multi-Audio-first ranking (`StreamScoring`: Multi-Audio > 4K > 1080p > 720p > SD), automatic in-player server failover across the ranked queue on startup `Source error`, and a live in-player **`Sources`** switcher plus enriched **`Quality`** and **`Audio`** dialogs.
- **v0.16.0 (`versionCode = 36`) — Apple TV-Grade Polish, Smoothness & Mobile Parity**:
  - Added `ui/theme/StreamFlowTypography.kt` (`StreamFlowType` type ramp with tight tracking, extra-bold display titles, no font padding; system sans for now, centralised for a future bundled font).
  - Upgraded `tvFocusEffect` to GPU-only spring scale + layered draw-phase shadow + subtle edge highlight (no real-time blur for Mali-470) and added `Modifier.tvClickable` (no ripple). Restyled shared capsule controls and dialog rows; expandable Watchlist/Trailer buttons collapse to 44dp icon circles and spring-expand their labels on TV focus, hover, or touch press.
  - Rebuilt Discover without the single-title featured hero: skeleton loading, compact filter pills, translucent Continue Watching cards, ranked Top Picks, artifact-free next-8 Coil poster preloads, and TMDB search/filters/watchlist/attribution intact; poster widths remain 142dp TV / 118dp mobile. Built-in `Open Cinema` / `Adaptive Test Streams` rows are hidden from Discover, TV initial focus goes to Discover content/filters (keeping the floating sidebar collapsed at launch), and the home catalog auto-refreshes on resume (60s cooldown) plus every 8 minutes while visible.
  - Redesigned Details with a full-bleed backdrop hero + floating back button, top-aligned `StreamFlowType` title/meta and action bar (Play, expandable Watchlist/Trailer), ringless episode shelf (300dp TV / 256dp mobile) and translucent source rows; all resolve/autoplay/failover logic preserved.
  - TV floating sidebar now uses spring width, label fade, dimming scrim + shadow while expanded, and `tvClickable`; TV website cards (224×132 / 248×132dp unchanged), dialogs, Settings, History, Favorites and Sources Hub share translucent glass surfaces and white/black focused states.
  - Mobile parity: floating translucent pill tab bar + pill toast, rebuilt mobile cards/buttons/filters/search field/dialogs, grouped Apple-style Settings, and restyled Library/History/Favorites.
  - Follow-up polish (same release): smooth `animateColorAsState` transitions for focus/selection toggles across TV and mobile controls, sidebar/tab items, chips, cards, episode cards and source rows; Details summary moved below the rating line in the hero; Sources moved into an animated right-side modal drawer opened from a Sources action button; Discover home adds canonical genre category chips (Action, Thriller, Sci-Fi, etc.) fed by TMDB genre IDs with cross-catalog single-shelf filtering; Details adds a bottom "More Like This" poster carousel (TMDB recommendations/similar with offline catalog genre/category fallback, tap to switch details and scroll to top).
- **v0.17.0 (`versionCode = 45`) — Roadmap Phases 0–6 (Signing/CI, Performance/Quality, Polish, Reliability, Feature Set, Background Updates)**:
  - **Phase 0 — Signing, CI & housekeeping**: Release builds require `keystore.properties` or `STREAMFLOW_KEYSTORE_FILE` / `STREAMFLOW_KEYSTORE_PASSWORD` / `STREAMFLOW_KEY_ALIAS` / `STREAMFLOW_KEY_PASSWORD` via `verifyReleaseSigning`; no debug-keystore fallback. `TMDB_API_KEY` falls back to an env var. `.github/workflows/android.yml` tests/lints/builds debug on push/PR and publishes signed tagged releases as `StreamFlow-<tag>.apk` + `.sha256`. Added `docs/PERFORMANCE_VALIDATION.md` and `scripts/perf-check.ps1`.
  - **Phase 1 — Hisense A71F harness**: Automated `adb` gfxinfo/meminfo/startup snapshot script and release checklist; physical TV run remains pending.
  - **Phase 2 — 60 fps, image quality & transitions**: Removed low-RAM RGB565 (ARGB_8888 everywhere); TMDB poster/backdrop/still sizes raised (`w500`/`w1280`/`w780`) with screen-sized hero and 16:9 stills. Added DataStore `screenTransitions` toggle (TV + Mobile Settings) gating a single-layer ~160 ms fade (`ExitTransition.None`) via `LocalScreenTransitionsEnabled`, auto-off when system animator scale is 0; Details drawer motion gated.
  - **Phase 3 — Apple TV polish**: First-launch TV sidebar hint; compact `FeaturedSpotlightRow`; Up Next Room v5 migration and >=94% completion episode advance with canonical progress keys; Continue Watching Up Next card.
  - **Phase 4 — Reliability & security**: Release `.apk.sha256` parsing and SHA-256 validation; installed package/signing-certificate verification before install (`UpdateIntegrity.kt`, `AppUpdateInstaller`); `ProviderHealthTracker` circuit breaker (3 consecutive failures/timeouts, 2 min cooldown) in `SourceResolver`; unit tests for integrity/checker/health tracker.
  - **Phase 5 — Feature set**: Per-series audio/subtitle track memory; local subtitle picker (SAF, cached, 5 MB cap, `LocalSubtitleConfig`); versioned JSON backup/restore (no secrets/tokens) with SAF export/import; Android TV Watch Next row publisher; Trakt device-code OAuth + throttled scrobble with user-supplied app credentials stored in DataStore; tests `BackupCodecTest`, `TraktPayloadsTest`.
  - **Phase 6 — Background update UX**: Hoisted update download state in `StreamFlowViewModel`; download dialog offers **Hide** (continues in background) + Cancel; on completion prompts **Install APK** / **Later** without auto-launch; Later hides dialog while keeping verified download ready and shows a dot on Settings / Check for Update (plus mobile ready notification); reopening Check for Updates shows Ready to Install. Focus moves to the active primary action across state transitions.
  - **Verification**: 120 unit tests pass; `lintDebug` 0 errors / 29 warnings; `assembleDebug` and signed R8 `assembleRelease` succeed (`v0.17.0`, `versionCode = 45`, 16,359,449 bytes / ~15.60 MB).
- **Scraper roadmap (priority order)**: Phase 1 native scraper suite complete; Phase 2 provider management/orchestration complete; Phase 3 Debrid/Torrentio playback complete; Phase 4 QuickJS/CloudStream plugin engine complete; Phase 5 native playback engine hardened to Media3-only in `v0.15.1`, external-handoff/track-warning hardening in `v0.15.2`, FFmpeg audio extension in `v0.15.3`, and Media3 `1.9.0` alignment + audit in `v0.15.4`. **Next: core Phase 6 — Hisense A71F hardware validation**, then Phase 7 release preparation.

## Future & Suggestion Plan

1. **Core Phase 6 — Hisense A71F Hardware Validation** *(next — use `docs/PERFORMANCE_VALIDATION.md` and `scripts/perf-check.ps1`)*: Validate frame times, 60 fps transitions toggle, ARGB_8888 image memory, sidebar hint, Up Next, backup/restore, local subtitles, Trakt, Watch Next row, hidden background update download + Later dot/notification, real MKV/AC3/EAC3/DTS playback via the FFmpeg extension, ASS/SSA behavior & VLC handoff, cold start time, APK size, and `adb shell dumpsys meminfo com.streamflow.app` (idle before/after Browser + 30-min playback).
2. **ABI Splits (`armeabi-v7a` / `arm64-v8a`)**: If the universal APK feels larger than desired on the A71F's ~8 GB free storage, enable Gradle ABI splits so TVs/phones only install their native `.so` files.
3. **Optional `libass` / Styled ASS-SSA Support (Only If Needed)**: If real-world anime playback on the A71F requires styled vector ASS/SSA subtitles *in-app*, evaluate a lightweight `libass` Media3 overlay rather than re-adding full `libmpv` or `libvlc-all`.
4. **Media3 Upgrade Path**: Keep `media3` and `org.jellyfin.media3:media3-ffmpeg-decoder` aligned on matching versions when upgrading (currently `1.9.0` + `1.9.0+1`).
5. **Core Phase 7 — Release Preparation (`v1.0.0`)**: Keep the legacy release signing key (same key as `v0.16.8`) in CI secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, `TMDB_API_KEY`) so in-place updates keep working, verify TV banner/icon and R8 shrinking, and run clean install + upgrade tests on TV and smartphone.