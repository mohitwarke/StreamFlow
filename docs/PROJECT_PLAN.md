# StreamFlow — Project Plan

## 1. Product Summary

StreamFlow is a lightweight, local-first universal streaming website browser packaged as a **single universal APK** for **Android TV** (primary target: Hisense A71F, Android 9 / API 28, 2 GB RAM) and **Android smartphones** (secondary target). It opens third-party streaming websites inside a single hardware-accelerated Android WebView with a native StreamFlow shell.

- **No scraping or video extraction**: Websites render their own catalogues and HTML5 players.
- **Cursor-free TV navigation**: Netflix/Prime-style D-pad navigation in native TV screens and spatial focus navigation inside WebView pages (no mouse cursor shown).
- **Runtime form-factor adaptation**: Detects TV vs. Smartphone at launch via `UiModeManager` + `FEATURE_LEANBACK` and renders `ui/tv/` or `ui/mobile/` while sharing 100% of `core/`, `data/`, and `browser/`.

## 2. Recommended Tech Stack & Compatible Versions

| Component | Version | Notes |
|---|---|---|
| Gradle | `8.9` | Wrapper-managed, Java 17 compatible |
| Android Gradle Plugin (AGP) | `8.7.3` | Stable, supports API 35 compileSdk |
| Kotlin | `2.0.21` | Compose compiler plugin built-in |
| Compile / Target SDK | `35` | Android 15 |
| Min SDK | `28` | Android 9 Pie (Hisense A71F) |
| Jetpack Compose BOM | `2024.12.01` | Stable Compose UI + Material 3 + Foundation |
| Compose for TV (`tv-material`) | `1.0.0` | Stable TV components (pair with standard `LazyRow`/`LazyColumn`, NOT deprecated `TvLazy*`) |
| Navigation Compose | `2.8.5` | Type-safe/route Compose navigation |
| Room (Phase 3) | `2.6.1` | Local websites, favorites, history |
| DataStore Preferences (Phase 3) | `1.1.1` | User-Agent, pop-up blocking, settings |
| Coil Compose (Phase 2) | `2.7.0` | Bounded favicon/logo caching |

## 3. Milestones & Completion Criteria

| Phase | Status | Scope | Deliverables | Completion Criteria |
|---|---|---|---|---|
| **Phase 1: Foundation** | **Complete** | Single `:app` Gradle project, version catalog, universal TV+Mobile manifest, `DeviceFormFactor`, dark theme, navigation shell | Buildable universal debug APK | `./gradlew assembleDebug` succeeds; launches on Android TV Emulator & Phone Emulator |
| **Phase 2: Android TV UI** | **Complete** | Left nav rail, Home carousels (Recently Visited, Favorites, Streaming, +Add), TV Add/Edit Website dialog, Settings screen, deterministic D-pad focus | Interactive TV UI with sample data | Full D-pad navigation with visible focus ring & focus restoration |
| **Phase 3: Data Layer** | **Complete** | Room DB, preloaded websites (including `cinejoy.pk`), custom URL validation (HTTP/HTTPS), Favorites, History, DataStore preferences | Persistent local website manager | Unit tests pass for URL validator & repository; CRUD persists across restarts |
| **Phase 4: Browser Core** | **Complete** | `BrowserEngine`, `WebViewEngine`, collapsible TV toolbar, cursor-free JS Spatial Navigation (`MutationObserver` for SPAs), native fullscreen (`onShowCustomView`), `onRenderProcessGone` crash recovery, pop-up/`intent://` blocking, media-key forwarding | First usable Android TV APK (`v0.1-tv`) | `cinejoy.pk` loads, navigates via D-pad without cursor, plays video fullscreen, cleanly destroys WebView on exit |
| **Phase 5: Smartphone UI** | **Complete** | Material 3 bottom nav, touch grid/list, compact touch browser toolbar, portrait/landscape support, Mobile User-Agent default | Complete single universal APK (`v0.2.0`) | Same APK adapts cleanly on both TV and Phone emulators |
| **Phase 6: Testing & Hisense A71F** | **In Progress** *(software/R8 verified; hardware test pending)* | Compatibility testing (`cinejoy.pk` + other sites), RAM/memory profiling on Hisense A71F (2 GB RAM), WebView diagnostics, history deduplication, ViewModel tests, R8 verification | Optimized universal APK (`v0.3.0`, 3.1 MB release) | Meets memory/stability targets on Hisense A71F |
| **Phase 7: Release Prep** | **In Progress** (`v0.17.0`; real keystore/CI secrets + hardware sign-off pending) | Hardened release signing (no debug fallback), CI release workflow with `.sha256`, R8 shrinking, signed release APK | Signed release universal APK | Clean install & upgrade on Android TV and smartphone |

### Roadmap Phases 0–6 (`v0.17.0`, `versionCode = 45`, uncommitted)

| Phase | Status | Summary |
|---|---|---|
| **0: Signing / CI / Housekeeping** | **Complete** | `keystore.properties` or `STREAMFLOW_*` env signing, `verifyReleaseSigning`, `.github/workflows/android.yml` (tests/lint/debug + tagged signed release with APK/SHA-256), env `TMDB_API_KEY`, perf validation docs/script. |
| **1: Hisense A71F Validation Harness** | **Complete (hardware run pending)** | `docs/PERFORMANCE_VALIDATION.md` + `scripts/perf-check.ps1` automate `gfxinfo`/`meminfo`/cold-start capture. |
| **2: 60 fps, Image Quality, Transitions** | **Complete** | ARGB_8888 on all devices (RGB565 removed), larger TMDB images + screen-sized hero/16:9 stills, DataStore `screenTransitions` toggle with ~160 ms single-layer fade (auto-off for animator scale 0) and gated Details drawer. |
| **3: Apple TV Polish** | **Complete** | First-launch TV sidebar hint, compact featured spotlight, Up Next via Room v5 with canonical progress key and 94% completion advance. |
| **4: Reliability & Security** | **Complete** | SHA-256 APK verification + package/signature check before install; provider circuit breaker (3 failures / 2 min) in `SourceResolver`. |
| **5: Larger Features** | **Complete** | Per-series track prefs, local subtitle import, versioned backup/restore (no secrets), Android TV Watch Next row, Trakt device-code OAuth + scrobble. |
| **6: Background Update UX** | **Complete** | Hide download while continuing in background, Install/Later completion prompt, ready state retained with Settings/Check-for-Update dot + mobile notification. |

## 4. Key Technical Risks & Mitigations

1. **Non-D-pad third-party websites**: Mitigated via lightweight JS Spatial Navigation helper (`MutationObserver` + focus ring + click dispatch) and TV remote media-key forwarding. *Known limitation*: cross-origin `<iframe>` video players cannot be inspected across origins due to Same-Origin Policy.
2. **2 GB RAM / Mali-470 MP OOM & renderer crashes**: Mitigated by single WebView instance, full teardown when leaving Browser, `onRenderProcessGone` recovery UI, bounded Coil cache (~10–15 MB), and avoiding blurs/heavy shadows.
3. **Android 9 System WebView age on Hisense A71F**: Modern SPAs (like `cinejoy.pk`, built with SvelteKit + ES modules) require an up-to-date Android System WebView for smooth JS and hardware `<video>` decoding. Documented in `TESTING_STRATEGY.md` as a device prerequisite check.
4. **Ad pop-ups & `intent://` hijacks**: Mitigated by blocking `window.open`/pop-ups and non-HTTP(S) schemes in `WebViewClient.shouldOverrideUrlLoading`.
5. **Update supply-chain / tampering**: Mitigated by `.apk.sha256` validation against the GitHub release asset, plus installed package-name and signing-certificate checks before launching the installer.
6. **Flaky sources slowing resolution**: Mitigated by `ProviderHealthTracker` opening a circuit for providers with 3 consecutive failures/timeouts for 2 minutes.
