# Project: StreamFlow — Android TV & Smartphone Streaming Browser

Act as a senior Android engineer, Kotlin developer and mobile application architect.

I want to build a production-quality Android application called **StreamFlow** from scratch.

Your responsibility is to plan the architecture, establish the development roadmap, identify dependencies and risks, and eventually help implement the application incrementally.

**Important: Start in planning mode. Do not begin implementing the entire application immediately. Inspect the workspace and development environment, prepare the architecture and execution plan, and identify any decisions that need verification.**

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

Do not scrape, extract or redistribute website content.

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

Do not implement GeckoView or a custom Chromium engine in the first release.

Keep the engine abstraction simple. Do not create unnecessary abstraction layers that increase complexity or memory consumption.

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

Do not implement a custom video extraction system.

Media3/ExoPlayer should only be considered later for authorized direct media streams if there is a demonstrable use case.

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

Do not expose unnecessary advanced settings in the MVP.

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

Do NOT implement these in the MVP:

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

# 12. Your First Assignment: Planning Only

Before writing application code, perform the following:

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

## Important execution rules

- Do not implement every feature in one operation.
- Do not install tools or change machine configuration without first explaining the required changes.
- Do not introduce unnecessary dependencies.
- Do not use unstable APIs simply because they appear in a tutorial.
- Do not assume that all streaming websites will support WebView playback.
- Do not silently change the product scope.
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

**Stop after completing the planning stage. Do not begin Phase 1 implementation until the plan has been reviewed.**

The goal is to build StreamFlow incrementally, with a working and tested application at every milestone.