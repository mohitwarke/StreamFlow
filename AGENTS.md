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
- Video player: Dual path — website's HTML5 player (native fullscreen via `onShowCustomView`) + in-app **AndroidX Media3 / ExoPlayer** (`SurfaceView`, hardware decoders first + `media3-ffmpeg-decoder` audio fallback for AC3/EAC3/DTS/TrueHD/FLAC/Opus/Vorbis/ALAC) for detected non-DRM HLS/DASH/MP4 streams (native Quality, Audio, Captions, speed, aspect picker, live WebView Cookie/Referer forwarding), with ASS/SSA + remaining unsupported-track compatibility warnings and VLC-first / custom high-contrast External Player picker (VLC / MX / Nova) handoff on unsupported formats
- Source resolution: Parallel `SourceResolver` combining Stremio-compatible addons, 17 native cloud scrapers, Debrid/Torrentio last-resort playback, and a QuickJS / CloudStream plugin engine (`integrations/plugins/`)
- Database: Room
- Preferences: DataStore
- Architecture: MVVM with lightweight manual DI (`AppContainer`)
- Async: Kotlin Coroutines and Flow
- Build: Single `:app` Gradle module (Kotlin DSL + version catalog)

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
│       │   │   ├── common/      (DeviceFormFactor, AppContainer, UrlValidator, VideoSourceUrlBuilder, AppUpdate*)
│       │   │   ├── backup/      (versioned JSON backup/restore repository + codec)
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
│       │   ├── integrations/
│       │   │   ├── addons/      (Stremio addon client, parsers, models)
│       │   │   ├── debrid/      (Real-Debrid, Premiumize, Torbox)
│       │   │   ├── plugins/     (QuickJS + CloudStream plugin engine)
│       │   │   ├── scrapers/    (17 native providers + Torrentio)
│       │   │   └── trakt/       (device-code OAuth + scrobble)
│       │   ├── playback/        (PlaybackManager, SourceResolver, ProviderHealthTracker, WatchNextPublisher, compatibility)
│       │   ├── player/          (NativePlaybackController, Media3 ExoPlayer)
│       │   └── ui/
│       │       ├── tv/
│       │       ├── mobile/
│       │       ├── sources/     (SourcesHubScreen)
│       │       ├── components/
│       │       └── theme/
│       └── res/
├── docs/
│   ├── PROJECT_PLAN.md
│   ├── ARCHITECTURE.md
│   ├── DEVELOPMENT_SETUP.md
│   ├── PERFORMANCE_VALIDATION.md
│   └── TESTING_STRATEGY.md
├── scripts/
│   └── perf-check.ps1
├── .github/workflows/android.yml
├── gradle/
│   └── libs.versions.toml
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── AGENTS.md        (this file — keep updated)
└── Plan.md          (project plan — keep updated)
```

## Working Guidelines

1. **Verify before changing**: Inspect the workspace, environment, and existing files before making changes.
2. **Implement completely**: Plan first for complex or ambiguous tasks; otherwise implement the requested work completely.
3. **Stay focused**: Keep changes focused on the request, but fix issues that block or directly affect the requested change.
4. **Documentation**: Update `AGENTS.md`, `Plan.md`, and relevant `docs/` when behavior, architecture, or setup changes and it helps future work.
5. **No secrets**: Never commit credentials or secrets into source code.
6. **Testing**: Build and verify after implementation. Add focused tests for new behavior.
7. **Git commits**: Never include `Co-authored-by` or AI attribution trailers in commit messages.
8. **Quality check**: Run relevant tests and Android Lint for affected code, and fix bugs found in new or affected code. When building an APK, report the current `versionName` and `versionCode`.

## Useful Documentation

- `AGENTS.md` — this file; update when project structure, constraints, or stack change.
- `Plan.md` — high-level project plan and roadmap.
- `docs/` — detailed planning documents (PROJECT_PLAN.md, ARCHITECTURE.md, DEVELOPMENT_SETUP.md, TESTING_STRATEGY.md).

## Current Phase & Handoff (New Machine / Next Session)

- **Latest (`v0.17.1`, `versionCode = 46`)**:
  - **Deterministic TV sidebar navigation**: Replaced Compose sibling-overlay focus in `TvFloatingSidebar` with a deterministic key state machine (`isSidebarOpen`, `sidebarFocusIndex`, `onPreviewKeyEvent` on root `Box`, unhandled `DPAD_LEFT` on `NavHost` container). `Left` opens the AMOLED Black Glass rail on the active route, `Up`/`Down` moves freely across all 6 tabs (no `OK` needed), `OK`/`Enter` opens the highlighted tab, and `Right`/`Back` closes directly back to the active screen. Verified live on `emulator-5554`.
  - **Full-bleed Apple TV Hero Banner & Search tab**: Replaced `FeaturedSpotlightRow` with edge-to-edge `AppleTvHeroBanner` featuring a floating `topBarOverlay` (filter pills, Search, Refresh), pagination dots, and proportional height; initial TV focus lands on the top `All` filter pill so the hero is never scrolled off-screen on launch. Added dedicated `SEARCH` destination right after `DISCOVER` (`SearchScreen`, focusing `All` on TV entry to avoid auto-opening the keyboard; `Left` on empty search input opens the sidebar, `Down` moves to `All` when IME is hidden); moved `HISTORY` under Settings → Privacy & Storage.
  - **Smoothness & live source updates**: Restored symmetric `200ms FastOutSlowInEasing` crossfades (`Motion.kt`), draw-phase `120ms` focus scaling (`TvFocus.kt`), background live source resolution during playback (`startLiveSourceResolution` / `stopLiveSourceResolution` in `StreamFlowViewModel`, keyed on `stream.url` in `NativeVideoPlayerScreen`), and cleaned up 5 unnecessary safe-call warnings in `CloudStreamPluginRuntime.kt`.
- **Previous (`v0.17.0`, `versionCode = 45`, roadmap Phases 0–6)**:
  - **Phase 0 — Signing/CI/Housekeeping**: `app/build.gradle.kts` reads release signing from gitignored `keystore.properties` or `STREAMFLOW_KEYSTORE_FILE` / `STREAMFLOW_KEYSTORE_PASSWORD` / `STREAMFLOW_KEY_ALIAS` / `STREAMFLOW_KEY_PASSWORD`, never falls back to the debug keystore, and gates `assembleRelease`/`bundleRelease` on `verifyReleaseSigning`. `TMDB_API_KEY` also falls back to the environment variable. `.github/workflows/android.yml` runs tests/lint/debug APK on push/PR, and on `v*` tags verifies tag == `versionName`, builds the signed release, publishes `StreamFlow-<tag>.apk` + `.sha256`. Added `docs/PERFORMANCE_VALIDATION.md` and `scripts/perf-check.ps1`.
  - **Phase 1 — Hisense A71F validation harness**: Automated adb frame/memory/startup snapshot script + performance checklist; physical-device pass is still pending on the user's TV.
  - **Phase 2 — 60 fps, image quality & transitions**: Removed RGB565 on low-RAM TVs (ARGB_8888 everywhere), raised TMDB images (`w500` posters, `w1280` backdrops, `w780` stills; hero sized to screen px, 16:9 episode stills). Added DataStore `screenTransitions` preference + TV/mobile Settings rows; `LocalScreenTransitionsEnabled` + `screenEnterTransition`/`screenExitTransition` gate a single-layer ~160 ms fade (`ExitTransition.None`), auto-off when system animator scale is 0; Details drawer animation gated too.
  - **Phase 3 — Apple TV polish**: TV first-launch sidebar hint overlay; compact `FeaturedSpotlightRow`; Up Next progression via Room v5 `MIGRATION_4_5` (`saveNextEpisodeProgress` moves a >=94% completed episode to the next episode card with canonical `canonicalProgressKey()` key); Continue Watching renders Up Next state.
  - **Phase 4 — Reliability & security**: `UpdateIntegrity.kt` + `AppUpdateChecker` `.apk.sha256` asset parsing + `AppUpdateInstaller` SHA-256 validation and installed-package/signing-certificate checks before install; `ProviderHealthTracker` circuit breaker (3 consecutive failures/timeouts → 2 min cooldown) wired into `SourceResolver`; added `UpdateIntegrityTest`, `ProviderHealthTrackerTest`, extended `AppUpdateCheckerTest`.
  - **Phase 5 — Larger features**: Per-series audio/subtitle track preferences auto-applied to next episodes; local subtitle picker (SAF `OpenDocument`, cached under `cacheDir/local_subtitles`, capped 5 MB, `LocalSubtitleConfig` MediaItem reattach); versioned JSON backup/restore (excludes TMDB/Debrid/Trakt secrets, plugin runtime state, tokens; URL validation + pruning; SAF export/import in Settings; runs on `Dispatchers.IO` and refreshes catalog + Watch Next after restore); Android TV Watch Next system row (`WatchNextPublisher`, `WRITE_EPG_DATA`, synced on progress changes/removals/history clear, max 12 items); Trakt device-code OAuth + throttled scrobble using user-supplied Trakt app Client ID/Secret stored only in DataStore (excluded from backups), with Settings connect/disconnect dialog.
  - **Phase 6 — Background update UX**: Update download state/job hoisted into `StreamFlowViewModel` (`updateDownload`, `startUpdateDownload`, `cancelUpdateDownload`, `installReadyUpdate`, `dismissUpdateDialog`). Downloading shows **Hide** (download continues in background) + Cancel; `ReadyToInstall` no longer auto-launches installer, prompts **Install APK** / **Later**, and focuses the new primary action across state changes. Choosing Later hides the dialog while keeping the verified download ready and showing a notification dot on the Settings page/tab and **Check for Updates** row (plus mobile ready notification); reopening Check for Updates shows the ready-to-install state.
  - **Verification**: `testDebugUnitTest` passes 120 tests (30 suites); `lintDebug` reports 0 errors / 29 non-actionable warnings; `assembleDebug` succeeds; signed R8 release APK builds via `assembleRelease` with env-var signing (`v0.17.0`, `versionCode = 45`, 16,359,449 bytes / ~15.60 MB). Still pending: physical Hisense A71F validation and real CI release secrets/keystore.
- **Previous (`v0.16.8`, `versionCode = 44`, including the work on top of `v0.16.7`)**:
  - **Embeds**: Disabled `superembed-vip` (`multiembed.mov/directstream.php`) and added **VidNest** (`https://vidnest.fun/movie/{TMDB_ID}`, `https://vidnest.fun/tv/{TMDB_ID}/{season}/{episode}`, TMDB-only) in `EmbedProviderRegistry`; provider order is `VIDsrc`, `SuperEmbed`, `VidNest`. Updated `SourcesHubScreen` copy and `EmbedUrlResolverTest`.
  - **Full synopsis**: Details hero now always renders the full synopsis (removed 3-line clamp / “Read full synopsis” toggle).
  - **Category Back**: `NativeDiscoverScreen` has `BackHandler` for category view (and open search); Back/Clear returns to Home at the saved scroll position and restores TV focus to the clicked genre card.
  - **Automatic updates**: `checkForAppUpdateAutomatically()` runs on launch, foreground resume, and reconnect (30 min interval, 45s retry after failures), auto-opens `AppUpdateDialog` until dismissed for that version, and `AppUpdateEffects` posts a local notification on mobile when backgrounded with a pending update (tap opens the popup; `POST_NOTIFICATIONS` added, requested on Android 13+ when the popup shows). Manual Settings check stays.
  - **TV smoothness**: `tvFocusEffect` animates scale/ring strictly in `graphicsLayer`/`drawWithContent` phase (zero recomposition per frame); focus/selection colors in shared TV controls, website cards, history rows, Details episode/source rows, TV dialogs and sidebar are instant (no per-frame `animateColorAsState`); removed `animateContentSize` layout animations; sidebar width switches instantly and its scrim animates in `drawBehind`; catalog refresh skips state updates when unchanged; added `app/src/main/baseline-prof.txt` for startup/Discover/Details/Compose hot paths.
  - **Code cleanup (Phase 1)**: Deleted obsolete `TvHomeScreen`/`MobileHomeScreen` and orphaned `TvContinueWatchingCard`/`MobileContinueWatchingCard`; removed disabled SuperEmbed VIP remnants (`SuperEmbedAvailabilityClient`, availability URL resolver, `SUPEREMBED_PAIR`, `subtitleLabel`); removed unused `PlaybackSession` data class, `PlaybackProviderRegistry.findSupportingProvider`, `ImdbDatasetTable`; dropped unused legacy round-icon PNG/XML resources (adaptive icon now lives in `mipmap-anydpi`, `roundIcon` removed) and unused `ui-tooling-preview` dependency; fixed `ModifierParameter`, `UseKtx`, and `StaticFieldLeak` lint warnings.
  - **Performance & resilience (Phase 2)**: Split large screens without behavior changes into `NativeDiscoverScreen` + `DiscoverComponents` + pure testable `DiscoverCatalogLogic`, and `NativeContentDetailsScreen` + `DetailsComponents`; remembered and bounded Coil requests (`.size()`, hardware, memory/disk/placeholder cache keys) for the Details hero, episode stills, info poster, and Discover search suggestions; extracted `PlayerProgressState` + `PlayerTimelineSection` (`PlayerTimeline.computePlayerTimeline`) so the player's 500 ms progress polling only invalidates the scrubber/timeline subtree; added `BoundedTtlCache` (64 entries, 2-minute TTL) + in-flight single-flight coalescing to `TmdbCatalogClient.getJson` (with `clearCachesForTests`); shared one OkHttp base client pool/dispatcher via `ScraperHttp.sharedBaseClient` for `ScraperHttp` and QuickJS `syncClient`/`redirectlessClient`; removed the remaining unused debug `ui-tooling` dependency (kept `material-icons-extended` because release R8/resource shrinking already trims unused icons and debug fidelity stays intact).
  - **Tests & verification (Phase 2/3)**: Added JVM tests `DiscoverCatalogLogicTest`, `PlayerTimelineTest`, and `BoundedTtlCacheTest`; `testDebugUnitTest` passes 107 tests, `lintDebug` reports 0 errors / 28 non-actionable warnings (dependency update notices, QuickJS `Aligned16KB`, `OldTargetApi`, `IconMissingDensityFolder`), `assembleDebug` and R8/resource-shrunk `assembleRelease` (including `lintVitalRelease`) succeed; signed universal release APK is `15.49 MB` at `versionName = "0.16.8"` / `versionCode = 44`.
- **Previous (`v0.16.2`, `versionCode = 38`)**: Movies filter crash fix, expanded TMDB catalog + live category fetch, search history & suggestions, and Apple TV scroll smoothness:
  - **Movies Filter Crash Fix & Categories Redesign**: Eliminated double `.focusRequester()` chaining, switched `NativePosterCarousel` to `itemsIndexed(..., key = ..., contentType = "poster")`, kept multi-row Movie/TV shelves intact (deduplicating globally only for category/search shelves), moved **`Categories`** after the first two visible sections, and redesigned genre cards (`AppleTvGenreCard`) with minimal matte dark gradients and a subtle glowing bottom accent bar.
  - **Expanded TMDB Movies & TV Catalog**: Increased `MAX_ITEMS_PER_ROW` to 20, expanded `TmdbCatalogClient.fetchDiscoverRows` to 27 requests (2 pages on core Popular/Top Rated Movie & TV rows plus dedicated TV genre rows), and added live multi-page `fetchCategoryCatalog` on category selection so every genre loads rich movie & series catalogs.
  - **Search History & Live Suggestions**: Added DataStore-persisted `searchHistory` (max 12, delete single / clear all) and instant clickable `SearchSuggestionsPanel` results with poster thumbnails beneath the search bar.
  - **Mobile/Laptop Scroll Fluidity**: Skipped `tvFocusEffect` animation/shadow layers on unfocused touch mobile cards, added `contentType` across `LazyColumn`/`LazyRow`, cached rating/metadata strings & brushes in `remember`, added Coil `memoryCacheKey` + `allowHardware(true)`, and restricted eager row preload to TV.
- **Previous (`v0.16.1`, `versionCode = 37`)**: Player split UI, offline auto-refresh, focus preservation, Continue Watching deduplication, Category crash fix & mobile icon polish:
  - **Video Player Split Quality & Sources + UX Polish**: Merged player `Sources` into the right side of the **`Quality`** split dialog (`QualityAndSourcesSplitDialog`, Quality tracks on left, Server Sources on right) with rich capability badges (`StreamScoring.capabilityTags`: Multi-Audio, resolution, HDR/Dolby Vision, HEVC/H.264/AV1, Atmos/5.1, `CC (N)`/Subtitles, format, size, and Verified/Playing/Failed status). Upgraded `NativeVideoPlayerScreen` with cinema gradient scrims, animated HUD, buffered scrubber track (`bufferedPositionMs`), remaining time (`-HH:MM:SS`), capability HUD badges, quick `Next Server` switch, and touch-lock controls.
  - **Offline Detection & Auto-Refresh**: Added `NetworkConnectivityObserver` + sarcastic/funny `OfflineStatusBanner` (*"Connect your internet"*) shown on Discover and Details when offline, automatically refreshing catalog and active Details/sources when internet reconnects.
  - **Exact Focus & Scroll Preservation**: Replaced early-return screens in `TvAppRoot`/`MobileAppRoot` with layered overlays (`nativeContentStack` for *More Like This*) + per-item `FocusRequester` restoration across Discover, Details episodes, TV Websites, TV Favorites, and TV History so pressing Back returns directly onto the opened card/episode.
  - **Details Spacing, Category Crash Fix & Apple TV Genre Cards**: Switched Details hero height to `IntrinsicSize.Min` to eliminate the gap between Play and Episodes; deduplicated `NativeDiscoverScreen` filtered rows and `NativePosterCarousel` items to prevent `LazyRow` duplicate-key crashes when selecting a category, and redesigned Categories into Apple TV-style gradient genre cards (`AppleTvGenreCard`).
  - **Continue Watching Deduplication & APK/Icon Polish**: Keyed native playback progress canonically (`streamflow://native/...` in `PlaybackSession.kt` + `PlaybackProgressDao.deleteDuplicateNativeEntries`) so playing across multiple source proxies creates a single Continue Watching card. Generated crisp watermark-free `SF` adaptive (`mipmap-anydpi-v26` + `#101A26` background) and legacy mobile launcher icons (`ic_launcher`, `ic_launcher_round`), moved `CatalogMerger.mergeByCategory` to `Dispatchers.Default`, and trimmed `DebugProbesKt.bin` / metadata in `packaging.resources.excludes`.
- **Previous (`v0.16.0`, `versionCode = 36`)**: Apple TV–grade UI polish pass across TV and mobile with all card sizes unchanged:
  - **Design system**: Added `ui/theme/StreamFlowTypography.kt` (`StreamFlowType` type ramp — extra-bold hero/screen/section titles, tight tracking, no font padding; system sans for now, centralised for a future bundled font). Upgraded `tvFocusEffect` to GPU-only spring scale + layered draw-phase shadow + subtle edge highlight (no blur for Mali-470), and added `Modifier.tvClickable` (no Material ripple). Restyled shared `UniversalActionButton` / `UniversalIconButton` / `UniversalDialogRow` as white-primary translucent-glass capsules; `UniversalActionButton(expandable = true)` starts icon-only and expands smoothly on TV focus, pointer hover, or touch press (used for Watchlist/Trailer).
  - **Discover & Details**: Rebuilt Discover without the single-title featured hero: skeleton loading, 30dp filter pills, translucent Continue Watching cards, ranked Top Picks, next-8 Coil poster preload, and TMDB search/attribution intact (poster widths still 142dp TV / 118dp mobile). Built-in `Open Cinema` and `Adaptive Test Streams` rows are hidden from Discover (Open Cinema hidden from browse; test/adaptive only via search terms), and the catalog auto-refreshes on return (60s cooldown) and every 8 minutes while visible so the home page stays dynamic. TV initial focus lands on Discover content/filter first (never the sidebar rail) so the left panel stays collapsed at launch. Details uses a full-bleed edge-to-edge backdrop with floating back button, `StreamFlowType` titles, top-aligned title/meta/action bar (Play, expandable Watchlist/Trailer), ringless episode cards (300dp TV / 256dp mobile), and translucent source rows with all resolve/autoplay/failover logic preserved.
  - **TV shell & secondary screens**: Floating sidebar now animates width with a spring, fades labels, draws a dimming scrim and deep shadow while expanded, and uses `tvClickable`; Website/Continue Watching cards (224×132 / 248×132dp unchanged), TV dialogs, Settings, History, Favorites and Sources Hub now share translucent glass cards and white/black focused states.
  - **Mobile parity**: Replaced the stock Material bottom bar with a floating translucent pill tab bar + pill status toast; rebuilt mobile components and Library/Settings/History/Favorites screens around glass cards, pill buttons/filters/search field, Apple-style grouped settings rows, and ringless tap feedback.
  - **Follow-up polish (same release)**: Smooth 150–180ms `animateColorAsState` transitions on focus/selection toggles across TV/mobile buttons, sidebar/tab items, filter/category chips, settings rows, website/continue-watching cards, episode cards and source rows. Movie/series summary moved into the Details hero directly below the rating line (`InfoSection` keeps genres/creators/cast only). Sources moved out of the inline Details column into an animated right-side modal drawer opened by a Sources action button (scrim/close button, Back-aware, closes before launching a stream/embed/site). Home Discover now derives canonical genre chips (`Action`, `Thriller`, `Sci-Fi`, etc.) from TMDB `genre_ids` + row inference, filtering across the whole catalog into a single genre-titled shelf and staying visible whenever search is blank. Details now shows a bottom **More Like This** poster carousel powered by TMDB recommendations/similar with offline catalog genre/category fallback; selecting a related title swaps the details content and scrolls back to top.
- **Previous (`v0.15.7`, `versionCode = 35`)**: Refined tvOS UI smoothness and built automatic Multi-Audio-first playback with server failover:
  - **TV Shell & Discover**: Replaced TV top bar with a collapsible icon-only `64.dp` floating left sidebar (`TvFloatingSidebar`) that smoothly expands over content (`232.dp`, zero layout shift) when focused, showing the live clock, nav rows, white focused pill, and *Channels & Sites* quick launch. Restored vertical 2:3 posters on Discover (`NativeDiscoverScreen`) with artwork-only GPU focus scaling, ranked *Top Picks For You*, removed the Featured hero banner, and compacted search + filter pills (`28.dp`) into a slim header.
  - **Details & Direct Episode Play**: Replaced vertical episode list with a horizontal 16:9 episode shelf (`EpisodeCard`), stacked *Sources* directly below *Episodes* (removing the tab barrier), added `@Immutable` stability on core UI models, and wired loading indicators on Play / Episode cards that wait for active server resolution and run a pre-flight HTTP reachability check (`SourceHealthProbe`).
  - **Multi-Audio Priority, Auto-Failover & Dynamic Player**: Unified `StreamScoring` ranks Multi-Audio streams highest, followed by `4K > 1440p > 1080p > 720p > 480p` (`HLS/DASH > MP4`). Passed the full ranked candidate queue to `NativeVideoPlayerScreen` so startup `Source error` / 403 / timeouts automatically fail over to the next server without stopping playback; added an in-player **`Sources`** server switcher alongside enriched **`Quality`** (`4K`/`Full HD`/`HD` + bitrate) and **`Audio`** (`N available` + channel/codec) dialogs.
- **Previous (`v0.15.6`, `versionCode = 34`)**: Apple TV-inspired UI refresh + performance pass on TV and mobile: neutral dark palette with `#0A84FF` accent, white focus rings, `tvFocusEffect` (GPU-only `graphicsLayer` scale + draw-phase ring) and Apple TV-style white focused buttons in shared controls; TV navigation moved from left rail to top tab bar with initial focus on the Discover hero; Discover redesigned with full-bleed hero, bold rails, 2:3 poster cards (rating badge, stable keys, real-size Coil requests, next-8 poster preload), restyled Continue Watching/Watchlist/search/filter pills; Details hero and episode/source rows restyled; Library/Settings/History/Favorites/SourcesHub/dialogs and mobile bottom nav aligned to the new colors and typography; all `SubcomposeAsyncImage` usages removed (now plain `AsyncImage`/layered fallback), Coil cache raised to 20/40 MB memory and 64/128 MB disk (`image_cache`), and `androidx.profileinstaller:1.4.1` added so library Baseline Profiles install automatically.
- **Previous (`v0.15.5`, `versionCode = 33`)**: Padded mobile `ic_launcher.png` mipmap icons (72% scale, matching `#0B101B` canvas, zero watermark); removed mobile top brand header while keeping `StreamFlowBrandHeader` on TV rail and Details; expanded TMDB Discover from 4 to **12 curated genre/discovery rows** fetched with bounded concurrency (`Semaphore(4)`), hid `"Adaptive Test Streams"` from the front Discover page (still searchable), and added **`FEATURED`** spotlight pill + **`Top Picks For You`** suggestions row.
- **Previous (`v0.15.4`, `versionCode = 32`)**: Aligned Media3 to `1.9.0` + `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1`; removed all TMDB API-key UI/manual entry (key comes only from build-time `BuildConfig.TMDB_API_KEY` via gitignored `local.properties`, UI receives `hasTmdbApiKey` only) and hardened the Debrid key dialog (starts blank, shows existing-key notice, offers Remove Key); codebase-wide bug/lifecycle audit fixes (destroy-guarded WebView callbacks, request-keyed BrowserScreen session state, guarded LaunchedEffect/scope launches, null-safe URL/error handling, removed `runBlocking` from QuickJS runtime, guarded catalog async loads); **redesigned navigation & Discover UI to be native-first and low-complexity** (`DISCOVER` is now the start/first screen with Featured Spotlight, Continue Watching, Watchlist, clean search/filter pills, and subtle `"Metadata by TMDB"` footer; `LIBRARY` Websites is second; `SOURCES` is third; removed `Add Addon`, `Add M3U`, saved-source chips, `"TMDB Connected"` clutter, and duplicated dialogs from Discover).
- **Previous (`v0.15.3`, `versionCode = 31`)**: Added `org.jellyfin.media3:media3-ffmpeg-decoder` (`DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON` in `Media3PlayerFactory.kt`) for in-app software decoding of AC3/EAC3/DTS/TrueHD/FLAC/Opus/Vorbis/ALAC while keeping hardware decoders preferred and staying on a single Media3 engine. `PlayerTrackCompatibility` suppresses legacy audio warnings when FFmpeg supports the track and continues warning for ASS/SSA subtitles and unsupported tracks.
- **Previous (`v0.15.2`, `versionCode = 30`)**: Hardened Media3-only external handoff — `PlayerTrackCompatibility` inspects Media3 tracks and shows an in-player notice for AC3/EAC3/DTS/TrueHD/AC4 audio or ASS/SSA subtitles, and unsupported-format errors make **Open in VLC** the primary action when VLC is installed (otherwise Choose External App), with Retry / Use Web Player / Other App as secondary actions. `NativeVideoPlayerScreen` now hosts the shared high-contrast external-player picker/chooser for browser and direct playback; libmpv remains removed since `v0.15.1`.
- **Previous (`v0.15.1`, `versionCode = 29`)**: Removed libmpv after the Hisense A71F fallback crash; `player/` keeps `NativePlaybackController` + `Media3PlaybackController` only (Media3 ExoPlayer hardware path). Removed `mpv-android-lib`, bundled `cacert.pem`, and the `PlayerEngine` preference/UI.
- **Scraper Roadmap (prioritized per user)**: Phase 1 native scraper suite (`v0.12.0`, `versionCode = 25`) complete; Phase 2 provider management + orchestration parity (`v0.13.0`, `versionCode = 26`) complete; Phase 3 Debrid/Torrentio playback (`v0.14.0`, `versionCode = 27`) complete; Phase 4 QuickJS/CloudStream plugin engine complete; Phase 5 dual-engine playback attempted (`v0.15.0`, `versionCode = 28`), libmpv removed in `v0.15.1` (`versionCode = 29`), Media3 external-handoff/track-warning hardening added in `v0.15.2` (`versionCode = 30`), the lean Media3 FFmpeg audio extension added in `v0.15.3` (`versionCode = 31`), and Media3 `1.9.0` alignment + API-key UI removal + codebase audit in `v0.15.4` (`versionCode = 32`). **Next: core Phase 6 — Hisense A71F hardware validation, then Phase 7 release preparation.**
- **Phase 1 (`v0.12.0`, `versionCode = 25`)**: Phase 1 native cloud scraper suite added under `app/src/main/java/com/streamflow/app/integrations/scrapers/` — 17 ported providers (CNCVerse, HdHub, MovieBox, HDhub4u, 4KHDHub, VegaMovies, Hindmoviez, MoviesDrive, Punkflix, PurStream, 111477, MoveNerds, 4Movies, LMScript, DesiFlix, AnimeSalt, AniZone; Torrentio parser ported but disabled) wired into `SourceResolver` in parallel with addons; `extraHeaders`/`language`/`size` forwarded to Media3. Unit tests cover registry order, candidate mapping, and failure isolation.
- **Historical handoff notes** (below): **Plan 2 M1–M9 Complete — Native TMDB Discover Diagnostics & Verified Open Cinema (`v0.10.1`, `versionCode = 18`)** — Added TMDB v3 + v4 Bearer token support and visible Discover error banner (surfaces HTTP 401 or ISP DNS blocks on `api.themoviedb.org`), replaced dead 403 Open Cinema URLs with verified 200 OK multi-audio/multi-subtitle adaptive HLS streams, 8 unit test suites (23 tests), Android Lint (0 errors), and signed `4.9 MB` universal release APK. Ready for final `v1.0.0` Hisense A71F sign-off.\n- **Added VIDsrc (`vidsrc.mov`) & SuperEmbed (`multiembed.mov`) as WebView-native player sources** — Registered both as preloaded websites (`site-vidsrc`, `site-superembed`) with `ORIGINAL_WEB` render mode and desktop User-Agent. Added `VideoSourceUrlBuilder` (`core/common/`) to construct embed URLs from IMDB/TMDB IDs with optional subtitle injection. Embed URLs are routed to `BrowserScreen` (WebView) instead of ExoPlayer, since both services expose iframe-only players (no direct stream URLs). No API keys required; no scraping; no DRM bypass.
- **Current Product & Architecture Decisions** (can evolve with user direction):
  - **Single Universal APK**: One APK supports both Android TV and smartphones via runtime `DeviceFormFactor` detection (`UiModeManager` + `FEATURE_LEANBACK`).
  - **Cursor-Free TV Navigation**: Netflix/Prime-style D-pad navigation on native screens and JS Spatial Navigation (focus ring + `MutationObserver` for SPAs, **no visible mouse cursor**) inside WebView pages, plus TV remote media-key forwarding.
  - **Video Player**: Website's own HTML5 `<video>` player expanded to native fullscreen via `WebChromeClient.onShowCustomView`, plus native direct-stream playback via Media3 ExoPlayer with hardware decoders first and the Jellyfin FFmpeg audio extension (`media3-ffmpeg-decoder`, kept by R8 rules, runtime `isFfmpegAudioAvailable` check) as lean fallback for AC3/EAC3/DTS/TrueHD/FLAC/Opus/Vorbis/ALAC; remaining unsupported audio and ASS/SSA subtitles show an in-player compatibility notice, and unsupported-format errors prefer VLC (then the External Player picker / Web Player / Retry). libmpv was removed in `v0.15.1` after a hardware crash.
  - **Representative Test Site**: `https://cinejoy.pk/` (inspected and confirmed to be a SvelteKit SPA using ES modules, client-side routing, and `/service-worker.js` — tracked via `doUpdateVisitedHistory` and `MutationObserver`).
  - **Build Toolchain**: Requires **JDK 17+** (verified with OpenJDK 21); APK targets `minSdk = 28` (Android 9) and `compileSdk = 36`.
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
