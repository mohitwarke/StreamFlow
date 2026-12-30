# StreamFlow — Repository Architecture

> **Status Snapshot**: Reflects StreamFlow `v0.15.4` (`versionCode = 32`).
> Each section explicitly distinguishes between **Implemented**, **Partially Implemented**, and **Planned** components.

---

## 1. Project Overview

**StreamFlow** is a lightweight, universal native-first movie, TV, and streaming website browser built for **Android TV** (primary target: Hisense A71F, Android 9 / API 28, 2 GB RAM) and **Android smartphones** (secondary).

- **Application ID**: `com.streamflow.app`
- **Packaging**: Single universal APK with runtime `DeviceFormFactor` detection (`TV` vs `MOBILE`).
- **Core Philosophy**:
  - Native-first discovery, watchlist, and playback via **AndroidX Media3 ExoPlayer** whenever a legitimate, accessible direct stream (HLS, DASH, MP4, WebM) is available.
  - Seamless **Android WebView** fallback with TV D-pad Spatial Navigation and on-demand Pointer Mode for embedded iframe players, interactive streaming websites, and Cloudflare/cross-origin challenges.
  - Strict memory and GPU discipline for 2 GB RAM Android 9 TVs (one active WebView at a time, bounded Coil caches, no simultaneous WebView + ExoPlayer decoding).

---

## 2. Technology Stack

| Layer | Technology / Library | Version / Detail | Status |
| :--- | :--- | :--- | :--- |
| **Language** | Kotlin | `2.3.0` (JVM 17 target) | Implemented |
| **Build System** | Gradle Kotlin DSL + Version Catalog | AGP `8.13.2`, KSP `2.3.0` | Implemented |
| **UI Framework** | Jetpack Compose | BOM `2024.12.01`, Material 3, `androidx.tv:tv-material:1.0.0` | Implemented |
| **Navigation** | Navigation Compose | `2.8.5` | Implemented |
| **Media Player** | AndroidX Media3 (ExoPlayer, HLS, DASH, UI) + Jellyfin FFmpeg Audio Decoder | `1.9.0` + `1.9.0+1` | Implemented |
| **Plugin Engine** | QuickJS (`quickjs-kt-android`) + CloudStream library | `1.0.0-alpha13`, CloudStream `v4.7.0` | Implemented |
| **Browser Engine** | Android System WebView (`WebViewEngine`) | `BrowserEngine` abstraction | Implemented |
| **Database** | Room (KSP) | `2.6.1`, DB schema version `4` | Implemented |
| **Preferences** | Jetpack DataStore (Preferences) | `1.1.1` | Implemented |
| **Image Loading** | Coil Compose | `2.7.0` (bounded cache) | Implemented |
| **Networking / JSON** | `HttpURLConnection` + `org.json` | Zero-extra-dependency HTTP client | Implemented |
| **Unit Testing** | JUnit 4 + `kotlinx-coroutines-test` + `org.json` | `4.13.2` / `1.9.0` / `20240303` | Implemented |

---

## 3. Repository Directory Structure

```text
StreamFlow/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   └── java/com/streamflow/app/
│       │       ├── MainActivity.kt
│       │       ├── StreamFlowApp.kt
│       │       ├── browser/               # WebViewEngine, BrowserScreen, AdBlockFilter, Stream detection
│       │       ├── core/
│       │       │   ├── common/            # AppContainer, DeviceFormFactor, DevicePerformanceProfile, UrlValidator
│       │       │   ├── database/          # Room database, entities, DAOs (v4)
│       │       │   ├── datastore/         # PreferencesDataStore
│       │       │   └── navigation/        # StreamFlowDestination
│       │       ├── data/
│       │       │   ├── local/             # PreloadedWebsites
│       │       │   ├── model/             # Domain models & BrowserPreferences
│       │       │   └── repository/        # WebsiteRepository, NativeCatalogRepository, PreferencesRepository
│       │       ├── feature/home/          # StreamFlowViewModel & UI state
│       │       ├── integrations/
│       │       │   ├── core/              # ContentSourceAdapter, SourceCapabilities, StreamContent
│       │       │   ├── embeds/            # EmbedProvider, EmbedProviderRegistry, EmbedUrlResolver
│       │       │   ├── providers/         # TmdbCatalogClient, OpenCatalogSourceAdapter, M3uPlaylistParser
│       │       │   ├── addons/            # Stremio addon client/parsers
│       │       │   ├── scrapers/          # 17 native providers + Torrentio
│       │       │   ├── debrid/            # Real-Debrid, Premiumize, Torbox
│       │       │   └── plugins/           # QuickJS + CloudStream plugin engine
│       │       ├── playback/              # PlaybackManager, SourceResolver, compatibility
│       │       ├── player/                # NativePlaybackController, Media3 ExoPlayer
│       │       └── ui/
│       │           ├── components/        # UniversalControls, WebsiteCard
│       │           ├── discover/          # NativeDiscoverScreen, NativeContentDetailsScreen
│       │           ├── mobile/            # MobileAppRoot & mobile screens
│       │           ├── theme/             # StreamFlowTheme, StreamFlowColors
│       │           └── tv/                # TvAppRoot & TV screens
│       └── test/java/com/streamflow/app/  # JVM unit tests
├── docs/
│   ├── ARCHITECTURE.md                    # This document
│   ├── DEVELOPMENT_SETUP.md
│   ├── PROJECT_PLAN.md
│   └── TESTING_STRATEGY.md
├── gradle/libs.versions.toml
├── AGENTS.md
├── Plan.md
└── README.md
```

---

## 4. Application Initialization Workflow

**Status**: **Implemented**

1. `StreamFlowApp` (`Application`, `ImageLoaderFactory`) lazily initializes:
   - `DevicePerformanceProfile` via `DevicePerformanceDetector.detect(this)` (inspects RAM/GPU tier to scale Coil memory/disk cache, select scraper concurrency `6` LOW_RAM / `10` STANDARD, and plugin concurrency `1` / `2`; ARGB_8888 is used on all tiers).
   - `AppContainer` (manual DI container).
   - `onTrimMemory` clears Coil's memory cache when UI is hidden.
2. `MainActivity` (`ComponentActivity`) runs `detectDeviceFormFactor(this)` (`UiModeManager` + `FEATURE_LEANBACK`) to choose `DeviceFormFactor.TV` or `DeviceFormFactor.MOBILE`.
3. `MainActivity` builds a native `FrameLayout` root containing `ComposeView` + a dedicated `fullscreenContainer` (`FrameLayout`) managed by `ActivityFullscreenVideoController` for WebView HTML5 fullscreen video.
4. `TvAppRoot` or `MobileAppRoot` creates `StreamFlowViewModel`, which ensures preloaded websites are seeded and triggers `refreshNativeCatalog()`.

```mermaid
flowchart TD
    A[StreamFlowApp.onCreate] --> B[Lazy DevicePerformanceDetector]
    A --> C[Lazy AppContainer]
    A --> D[Coil ImageLoaderFactory]
    E[MainActivity.onCreate] --> F[detectDeviceFormFactor]
    E --> G[Create root FrameLayout + fullscreenContainer]
    E --> H[Observe themeMode from PreferencesRepository]
    F -->|TV| I[Compose TvAppRoot]
    F -->|MOBILE| J[Compose MobileAppRoot]
    I --> K[StreamFlowViewModel init: seed websites + refreshNativeCatalog]
    J --> K
```

---

## 5. AppContainer and Dependency Management

**Status**: **Implemented**

`AppContainer` (`core/common/AppContainer.kt`) provides lightweight manual dependency injection with lazy singletons scoped to `Application`:

- `database`: `StreamFlowDatabase.create(appContext)`
- `preferencesDataStore`: `PreferencesDataStore(appContext, defaultFormFactor)`
- `websiteRepository`: `LocalWebsiteRepository(websiteDao, historyDao, playbackProgressDao, preferencesDataStore)`
- `preferencesRepository`: `LocalPreferencesRepository(preferencesDataStore)`
- `nativeCatalogRepository`: `LocalNativeCatalogRepository(watchlistDao, nativeSourceDao)`

```mermaid
flowchart LR
    App[StreamFlowApp] --> AC[AppContainer]
    AC --> DB[StreamFlowDatabase v4]
    AC --> DS[PreferencesDataStore]
    AC --> WR[LocalWebsiteRepository]
    AC --> PR[LocalPreferencesRepository]
    AC --> NCR[LocalNativeCatalogRepository]
    DB --> WR
    DS --> WR
    DS --> PR
    DB --> NCR
    VMF[StreamFlowViewModel.Factory] --> VM[StreamFlowViewModel]
    WR --> VM
    PR --> VM
    NCR --> VM
```

---

## 6. TV and Mobile Navigation Architecture

**Status**: **Implemented**

Both `TvAppRoot` and `MobileAppRoot` share `StreamFlowDestination` routes (native-first order):
- `DISCOVER` (`discover` — **Start destination**: Featured Spotlight, Continue Watching, Watchlist, poster carousels, search)
- `LIBRARY` (`library` / Websites — second tab)
- `SOURCES` (`sources` / Sources hub — third tab: addons, M3U playlists, scrapers, plugins, debrid)
- `FAVORITES` (`favorites` — TV rail)
- `HISTORY` (`history` — TV rail & Mobile bottom bar)
- `SETTINGS` (`settings`)

**Overlay Precedence** (shared pattern in both `TvAppRoot` and `MobileAppRoot`):
1. `activeDirectPlayback` -> renders `NativeVideoPlayerScreen` full-screen.
2. `activeBrowserRequest` -> renders `BrowserScreen` above `NativeContentDetailsScreen` (so Back from an embed player returns cleanly to movie/show details).
3. `selectedNativeContent` -> renders `NativeContentDetailsScreen`.
4. Main `NavHost` with TV left navigation rail (`TvAppRoot`) or Mobile bottom `NavigationBar` (`MobileAppRoot`).

---

## 7. UI / ViewModel / Repository Relationships

**Status**: **Implemented**

- `StreamFlowViewModel` combines 5 reactive flows into `StateFlow<StreamFlowUiState>`:
  1. `websiteRepository.observeWebsites()`
  2. `websiteRepository.observeHistory()`
  3. `websiteRepository.observeContinueWatching()`
  4. `preferencesRepository.observePreferences()`
  5. `nativeSnapshotFlow` (`watchlist`, `nativeSources`, `nativeCatalog`, `isLoadingCatalog`, `catalogError`)
- Plus `statusMessage` transient notifications.
- `StreamFlowUiState` exposes derived properties (`recentlyVisited`, `favorites`, `streamingWebsites`, `officialWebsites`).

---

## 8. Catalogue Data Architecture

**Status**: **Implemented (TMDB + User Addons + VidSrc Feeds + IMDb Client + Open Cinema + M3U + CatalogMerger)**

`LocalNativeCatalogRepository.loadCatalog(sources, tmdbApiKey)` fetches sources **concurrently** (`coroutineScope` + `async`) and merges them via `CatalogMerger.mergeByCategory`:
1. **TMDB** (`TmdbCatalogClient.fetchDiscoverRows(tmdbApiKey)`) — Trending Today, Popular Movies, Top Rated Movies, Popular TV Shows.
2. **User-Supplied Stremio-Compatible Addons** (`StremioAddonClient`) — manifest verification + bounded `/catalog/{type}/{id}.json` rows (stored in existing `native_sources` table with `addon-` ID prefix; zero DB migration).
3. **VidSrc Catalogue Feeds** (`VidSrcCatalogClient` via `CatalogProviderRegistry`) — Latest Movies, Recently Added Movies, Latest TV Shows, Latest Episodes (note: `vidsrc.mov/vapi/*` currently returns HTTP 404 upstream; handled gracefully without blocking other sources).
4. **IMDb Catalogue Provider** (`ImdbCatalogRepository` / `ImdbCatalogSearchClient`) — External indexer contract + direct IMDb ID lookup via TMDB `/find/{imdb_id}`.
5. **Open Cinema** (`OpenCatalogSourceAdapter`) — built-in Creative Commons / open adaptive HLS test streams.
6. **User M3U Playlists** (`M3uPlaylistParser`) — bounded up to 750,000 chars / 300 items per playlist.

```mermaid
flowchart TD
    NCR[LocalNativeCatalogRepository.loadCatalog] --> TMDB[TmdbCatalogClient]
    NCR --> ADDON[StremioAddonClient]
    NCR --> VIDSRC[VidSrcCatalogClient]
    NCR --> IMDB[ImdbCatalogRepository]
    NCR --> OPEN[OpenCatalogSourceAdapter]
    NCR --> M3U[M3uPlaylistParser]
    TMDB --> MERGE[CatalogMerger]
    ADDON --> MERGE
    VIDSRC --> MERGE
    IMDB --> MERGE
    OPEN --> MERGE
    M3U --> MERGE
```

### Parallel Stream Resolution (`playback/SourceResolver.kt`)

When opening a movie or TV episode in `NativeContentDetailsScreen`, `SourceResolver` runs direct stream checks, installed Stremio-compatible addons, the 17 built-in native cloud scrapers, and enabled plugins in parallel with separate regular/plugin/retry pools sized by `DevicePerformanceProfile` (`6` scrapers and `1` plugin on LOW_RAM, `10` / `2` on STANDARD; per-source `withTimeoutOrNull(budgetMs)`). Providers are ordered priority → regular → plugin → anime-only, lower-tier candidates publish immediately, retries are limited to bounded opt-in transient failures, and results flow as deduplicated, quality-ranked `ResolvedStreamCandidate`s into the **Native Streams** shelf while **Web Embed Players** (`VIDsrc`, `SuperEmbed`) and **Saved Websites** stay available as WebView fallbacks. `LocalNativeCatalogRepository` shares in-flight work through persistent `ResolutionSession`s and a bounded TTL cache, so Details, Play, episode switches, and live playback resolution reuse the same session instead of launching duplicate provider runs.

```mermaid
flowchart LR
    DET[NativeContentDetailsScreen] --> SR[SourceResolver channelFlow]
    SR --> DIRECT[Direct Open Cinema / M3U]
    SR --> ADD1[User Addon 1]
    SR --> ADD2[User Addon N]
    DIRECT --> UI[Ranked Native Streams Cards]
    ADD1 --> UI
    ADD2 --> UI
    UI --> PM[PlaybackManager -> Media3 ExoPlayer]
```

---

## 9. IMDb Integration

**Status**: **Implemented (Client Contract, ID Normalization & TMDB `/find` Lookup)** | **External Service Required (Full TSV Dataset Indexing)**

- `ImdbContentIdentity.kt`: `ImdbIdParser` (`tt...` normalization), `ImdbTitleRecord`, `ImdbDatasetTable` enum documenting external dataset tables.
- `ImdbCatalogProvider.kt` & `ImdbCatalogRepository.kt`: Source-independent provider contract with pagination and TMDB enrichment.
- `ImdbCatalogSearchClient.kt`: Bounded LRU cache (128 entries), direct IMDb ID lookup via TMDB `/find/{imdb_id}?external_source=imdb_id`, and optional external indexing service endpoints (`/titles/top`, `/titles/search`, `/titles/{imdbId}`).
- **Constraint**: Large IMDb TSV datasets are never embedded in the APK or downloaded onto the 2 GB RAM Android TV device.

---

## 10. TMDB Integration

**Status**: **Implemented**

`TmdbCatalogClient` (`integrations/providers/TmdbCatalogClient.kt`):
- Supports both TMDB v3 API keys (`?api_key=`) and v4 Bearer Read Access Tokens (`Authorization: Bearer ...`).
- `fetchDiscoverRows`: Trending Today, Popular Movies, Top Rated Movies, Popular TV Shows (capped at 16 items/row, `w342` posters, `w780` backdrops).
- `searchMulti`: `/search/multi`.
- `fetchYoutubeTrailerUrl`: `/{movie|tv}/{id}/videos`.
- `fetchMovieDetails` & `fetchTvDetails`: Full details with `append_to_response=external_ids,credits,videos` (genres, runtime, cast, directors/creators, IMDb ID, seasons).
- `fetchTvSeasonEpisodes`: `/tv/{id}/season/{season_number}` for native episode lists.
- `fetchExternalIds` & `findByImdbId`: Cross-provider ID resolution.
- Actionable error diagnostics for HTTP 401 and ISP DNS blocks on `api.themoviedb.org`.

---

## 11. VidSrc Catalogue Integration

**Status**: **Implemented**

- **Catalogue Feeds** (`integrations/catalog/VidSrcCatalogClient.kt`, `VidSrcJsonParser.kt`):
  - Fetches `/vapi/movie/new`, `/vapi/movie/add`, `/vapi/tv/new`, `/vapi/tv/add`, and `/vapi/episode/latest` with pagination (`/{page}`), bounded page cache (12 pages), and optional TMDB metadata enrichment.
  - Strictly catalogue-only: never treats feed items as direct HLS/DASH/MP4 playback URLs.
- **Embed Playback** (`EmbedProviderRegistry`):
  - `vidsrc` (`https://vidsrc.mov/embed/movie/{id}` and `https://vidsrc.mov/embed/tv/{id}/{s}/{e}`) with `IMDB` and `TMDB` support and `sub.info` subtitle parameter.

---

## 12. SuperEmbed Integration

**Status**: **Implemented**

- **URL Resolution** (`EmbedProviderRegistry`, `EmbedUrlResolver`):
  - `superembed-vip`: `https://multiembed.mov/directstream.php?video_id={id}{tmdbFlag}` (and `&s={s}&e={e}`), `SUPEREMBED_PAIR` subtitle params (`sub_url`, `sub_label`), `availabilityCheckTemplate` (`&check=1`).
  - `superembed-std`: `https://multiembed.mov/?video_id={id}{tmdbFlag}` (and `&s={s}&e={e}`).
- **Availability Checks** (`SuperEmbedAvailabilityClient.kt`):
  - Queries `&check=1` with bounded LRU cache and returns `ProviderAvailabilityStatus` (`AVAILABLE`, `UNAVAILABLE`, `UNKNOWN`, `NETWORK_ERROR`).
  - Network failures return `NETWORK_ERROR` (never misclassified as `UNAVAILABLE`).
  - `AVAILABLE` (`1`) indicates VIP embed availability, not a raw direct Media3 stream.

---

## 13. Unified Content Identity and ID Matching

**Status**: **Implemented** (`integrations/core/ContentIdentity.kt`)

- `ContentIdentity` with `imdbId`, `tmdbId`, `IdentityContentType` (`MOVIE`, `TV`, `EPISODE`), `imdbEpisodeId`, `seasonNumber`, `episodeNumber`, `alternativeTitles`.
- `ContentType` on `StreamContent` supports `MOVIE`, `SERIES`, `EPISODE`, `LIVE_CHANNEL`.
- `ContentIdentityMatcher` implements deterministic matching:
  1. Match by TMDB ID (+ compatible type).
  2. Match by IMDb ID (+ compatible type).
  3. Fallback: exact normalized title + releaseYear + type (never merges on similar title alone).
  4. `merge` & `deduplicate` preserve both IDs and enrich missing metadata.

```mermaid
flowchart TD
    A[Incoming Content Item] --> B{Has TMDB ID?}
    B -->|Yes| C[Match by TMDB ID + ContentType]
    B -->|No| D{Has IMDb ID?}
    C -->|Not Found| D
    D -->|Yes| E[Match by IMDb ID + ContentType]
    D -->|No| F[Fallback: Normalized Title + Year + ContentType]
    E -->|Not Found| F
    C -->|Found| G[Merge Metadata & Preserve Both IDs]
    E -->|Found| G
    F -->|Found| G
    F -->|Not Found| H[Create New Unified Record]
```

---

## 14. Movie Discovery and Details Workflow

**Status**: **Implemented**

1. User opens **Discover** (`NativeDiscoverScreen`).
2. Browse grouped horizontal rows (`Trending Today`, `Popular Movies`, `Top Rated Movies`, `Open Cinema`, etc.) or filter by `All`, `Watchlist`, `Movies`, `TV Shows`, `Live TV`, or search locally + TMDB online.
3. Selecting an item opens `NativeContentDetailsScreen`, showing backdrop/poster, title, year, rating, description, Watchlist toggle, Trailer button, Direct Play (if `streamUrl` present), Embed Sources (`VIDsrc`, `SuperEmbed VIP`, `SuperEmbed`), and Saved Websites fallback.

```mermaid
flowchart LR
    D[NativeDiscoverScreen] -->|Select Movie| DET[NativeContentDetailsScreen]
    DET -->|Has streamUrl| NP[NativeVideoPlayerScreen]
    DET -->|Select Embed Provider| BR[BrowserScreen WebView]
    DET -->|Watch Trailer| BR
    DET -->|Open Saved Website| BR
```

---

## 15. TV Series, Seasons and Episodes Workflow

**Status**: **Implemented**

- `NativeContentDetailsScreen` fetches `TmdbContentDetails` (seasons list) and `TmdbEpisodeDetails` (per-season episodes with title, overview, air date, runtime) via `StreamFlowViewModel`.
- Falls back to manual Season/Episode steppers when offline or when no TMDB key is configured.
- Selected season & episode numbers are forwarded to `PlaybackManager` -> `EmbedUrlResolver` for `VIDsrc` / `SuperEmbed`.

```mermaid
flowchart LR
    D[NativeDiscoverScreen] -->|Select Series| DET[NativeContentDetailsScreen]
    DET -->|Load TMDB Seasons & Episodes| EP[Select Season & Episode]
    EP --> PM[PlaybackManager]
    PM --> RES[EmbedUrlResolver]
    RES --> BR[BrowserScreen]
```

---

## 16. Playback Architecture

**Status**: **Implemented (`PlaybackManager` + `PlaybackProviderRegistry`)**

- `PlaybackManager` (`playback/PlaybackManager.kt`) routes all `PlaybackRequest`s through `PlaybackProviderRegistry`:
  1. `DirectUrlPlaybackProvider`: Validates direct stream URLs via `PlaybackCompatibilityChecker` and produces `PlaybackResult.NativeStream` (used by Open Cinema, M3U playlists, and direct streams).
  2. `WebViewPlaybackProvider`: Resolves `EmbedProvider`s (`VIDsrc`, `SuperEmbed`) or `webPageUrl`s into `PlaybackResult.WebViewFallback` (`BrowserLaunchRequest`).
- Both `TvAppRoot` and `MobileAppRoot` route direct and embed playback through `PlaybackManager`.

```mermaid
flowchart TD
    START[PlaybackRequest] --> PM[PlaybackManager]
    PM --> COMPAT{PlaybackCompatibilityChecker}
    COMPAT -->|Direct HLS/DASH/MP4/WebM| MEDIA3[NativeVideoPlayerScreen Media3]
    COMPAT -->|Embed / Webpage / Blob / DRM| WEB[BrowserScreen WebView]
    WEB --> OBS[MediaRequestObserver + StreamUrlClassifier]
    OBS -->|Direct Stream Detected & Auto-Launch| MEDIA3
    OBS -->|MSE / Blob / Cross-Origin| WV_PLAY[Continue in WebView HTML5 / Fullscreen]
    MEDIA3 -->|Fallback to Web| WEB
    MEDIA3 -->|Open External| EXT[ExternalPlayerLauncher]
```

---

## 17. Native Playback Workflow (Media3 ExoPlayer)

**Status**: **Implemented (`NativePlaybackController` + `Media3PlaybackController`)**

- `Media3PlayerFactory` builds `ExoPlayer` with `DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON` (hardware decoders preferred; bundled `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1` handles AC3/EAC3/DTS/TrueHD/FLAC/Opus/Vorbis/ALAC in-app when hardware cannot), `DefaultHttpDataSource.Factory` (forwarding `Referer`, `Origin`, `Cookie`, and `User-Agent`), sidecar `SubtitleConfiguration`s, and bounded `DefaultLoadControl` (12s min, 30s max, 1s playback, 2s rebuffer) tuned for 2 GB RAM Android TVs.
- `app/proguard-rules.pro` keeps `FfmpegAudioRenderer` and `FfmpegLibrary` so R8 release shrinking does not strip reflective renderer loading.
- `PlayerErrorMapper` classifies `PlaybackException` into DRM/protected, unsupported codec/format, or network errors and carries the `PlaybackDecisionState` into `NativePlayerState`.
- `PlayerTrackCompatibility` inspects Media3 track metadata with runtime `Media3PlayerFactory.isFfmpegAudioAvailable` detection — suppressing legacy audio warnings when FFmpeg supports the track, while still warning for unsupported tracks and ASS/SSA subtitles (recommending an external player like VLC).
- `NativePlaybackController` remains the small abstraction seam; `Media3PlaybackController` is the sole native engine (libmpv was removed in `v0.15.1` after its fallback crashed on the Hisense A71F).
- Fatal playback errors surface the native error dialog. Unsupported-format errors make **Open in VLC** primary when `org.videolan.vlc` is installed (otherwise **Choose External App**), with Retry, Use Web Player (when available), Other App / External App, and Back to Site secondary. The shared high-contrast VLC/MX/Nova picker is hosted by `NativeVideoPlayerScreen`, so direct Discover playback and browser-extracted streams behave consistently and avoid a second bundled decoding engine.
- Supports Quality, Audio track, Subtitle/Caption, Speed (`0.5x`–`2.0x`), Aspect ratio (`Fit`/`Zoom`/`Stretch`), seeking, resume, periodic progress saving, and Retry.

```mermaid
stateDiagram-v2
    [*] --> Initializing: Media3PlayerFactory.create
    Initializing --> Buffering: setMediaItem + prepare()
    Buffering --> Playing: STATE_READY + playWhenReady
    Playing --> Buffering: Rebuffer
    Playing --> Paused: User Pause / Lifecycle onPause
    Paused --> Playing: User Play
    Playing --> Error: onPlayerError -> PlayerErrorMapper
    Buffering --> Error: onPlayerError -> PlayerErrorMapper
    Error --> Buffering: Retry
    Error --> WebViewFallback: Use Web Player
    Playing --> [*]: onDispose -> release() + saveProgress
```

---

## 18. WebView Playback Workflow

**Status**: **Implemented (`browser/WebViewEngine.kt`, `browser/BrowserScreen.kt`)**

- Single `WebView` instance per active `BrowserScreen`; destroyed completely on exit (`loadUrl("about:blank")`, `stopLoading()`, `removeAllViews()`, `destroy()`).
- Hardware-accelerated (`LAYER_TYPE_HARDWARE`, `RENDERER_PRIORITY_IMPORTANT`).
- Fullscreen HTML5 video via `WebChromeClient.onShowCustomView` -> `ActivityFullscreenVideoController` in `MainActivity`.
- TV interaction:
  - Smart D-pad Spatial Navigation (`TvSpatialNavigationScript`) by default.
  - On-demand Pointer Mode (`dispatchTouchEvent` cursor) — automatically enabled for TV embed sessions (`isEmbedPlayer = true`) where cross-origin iframes cannot be reached by JS spatial navigation.
- Crash recovery for `onRenderProcessGone`.

```mermaid
flowchart TD
    WV[WebViewEngine] --> REQ[Load Embed or Site URL]
    REQ --> HTML5[Website HTML5 Video / Iframe]
    HTML5 --> FS[onShowCustomView Fullscreen]
    HTML5 --> OBS[MediaRequestObserver]
    OBS -->|Direct Stream Found| OPT[Native Player / External Player]
    OBS -->|MSE / Blob / Cross-Origin| STAY[Stay in WebView Playback]
```

---

## 19. Stream Detection and Compatibility Checking

**Status**: **Implemented (`StreamUrlClassifier` + `MediaRequestObserver` + `PlaybackCompatibilityChecker`)**

- `MediaRequestObserver` processes intercepted `WebViewEngine.shouldInterceptRequest` calls:
  - Explicitly marks `blob:`, `data:`, `mediastream:` as `NO_DIRECT_STREAM_EXPOSED` (never treated as direct streams).
  - Detects sidecar subtitles (`.vtt`, `.srt`, `.ass`, `.ssa`, `.ttml`, excluding thumbnail VTT sprites).
  - Uses `StreamUrlClassifier` to detect HLS/DASH/MP4/WebM candidates and rank master playlists over single-resolution variants while supporting multi-server host switches.
  - Captures `Referer`, `Origin`, `Cookie`, and `User-Agent` and updates `BrowserState.decisionState` (`PlaybackDecisionState`).

---

## 20. External Player Integration

**Status**: **Implemented** (`browser/ExternalPlayerLauncher.kt`)

- Queries installed video players (`PackageManager.queryIntentActivities` for `video/*` `ACTION_VIEW`).
- Presents a shared high-contrast custom picker dialog (`ui/components/ExternalPlayerPickerDialog.kt`, works reliably on Android TV without system chooser issues) prioritizing VLC, MX Player, and Nova Video Player.
- `selectPreferredPlayer` detects VLC (`org.videolan.vlc`) so unsupported-format and track-warning UI can offer a one-tap VLC handoff; when VLC is absent, the picker or system chooser remains available.
- Passes stream URL, title, and HTTP headers (`headers` array / `Referer` / `User-Agent`).

---

## 21. M3U Playlist Workflow

**Status**: **Implemented** (`integrations/providers/M3uPlaylistParser.kt`, `LocalNativeCatalogRepository`)

1. User adds an M3U URL via Discover -> `+ M3U`.
2. `UrlValidator` validates `http://` or `https://` scheme.
3. Saved to Room `native_sources` table (`NativeSourceEntity`).
4. On catalog load, `fetchM3uTextBounded` reads at most `750,000` characters, and `M3uPlaylistParser.parse` extracts up to `300` `#EXTINF` entries (`tvg-logo`, `group-title`, `tvg-name`, VOD vs Live classification).

---

## 22. Open Cinema Integration

**Status**: **Implemented** (`integrations/providers/OpenCatalogSourceAdapter.kt`)

- Provides 5 built-in Creative Commons / open adaptive HLS streams (e.g., *Tears of Steel*, *Angel One*, *Big Buck Bunny*, Apple *bipbop* adaptive demos) with direct `.m3u8` URLs so native Discover, Details, Watchlist, and Media3 ExoPlayer work out of the box with zero configuration.

---

## 23. Room Database Architecture

**Status**: **Implemented** (`core/database/StreamFlowDatabase.kt`, version `4`)

Entities:
- `websites` (`WebsiteEntity`): Preloaded & user-saved streaming sites (`id` PK, `name`, `url`, `category`, `isFavorite`, `isPreloaded`, `lastVisitedAt`, `preferredUserAgent`, `renderMode`).
- `history` (`HistoryEntity`): Visited pages (`id` PK auto, `websiteId`, `title`, `url`, `visitedAt`).
- `playback_progress` (`PlaybackProgressEntity`): Resume positions (`mediaKey` PK, `websiteId`, `title`, `pageUrl`, `streamUrl`, `positionMs`, `durationMs`, `updatedAt`).
- `watchlist` (`WatchlistEntity`): Saved native items (`contentId` PK, `sourceId`, `sourceName`, `title`, `posterUrl`, `description`, `contentType`, `category`, `releaseYear`, `streamUrl`, `addedAt`).
- `native_sources` (`NativeSourceEntity`): User M3U playlists (`id` PK, `name`, `playlistUrl`, `addedAt`).

Migrations: `1 -> 2` (`preferredUserAgent`), `2 -> 3` (`renderMode` + `playback_progress`), `3 -> 4` (`watchlist` + `native_sources`).

```mermaid
erDiagram
    WEBSITES {
        string id PK
        string name
        string url
        string category
        boolean isFavorite
        boolean isPreloaded
        long lastVisitedAt
        string preferredUserAgent
        string renderMode
    }
    HISTORY {
        long id PK
        string websiteId FK
        string title
        string url
        long visitedAt
    }
    PLAYBACK_PROGRESS {
        string mediaKey PK
        string websiteId FK
        string title
        string pageUrl
        string streamUrl
        long positionMs
        long durationMs
        long updatedAt
    }
    WATCHLIST {
        string contentId PK
        string sourceId
        string sourceName
        string title
        string contentType
        string streamUrl
        long addedAt
    }
    NATIVE_SOURCES {
        string id PK
        string name
        string playlistUrl
        long addedAt
    }
    WEBSITES ||--o{ HISTORY : "optional websiteId"
    WEBSITES ||--o{ PLAYBACK_PROGRESS : "optional websiteId"
```

---

## 24. DataStore Preferences

**Status**: **Implemented** (`core/datastore/PreferencesDataStore.kt`)

Stores `BrowserPreferences`:
- `userAgentMode` (`DESKTOP` / `MOBILE`)
- `blockPopups`, `clearCacheOnExit`, `tvPerformanceMode`, `lowRenderMode`, `screenTransitions`
- `themeMode` (`AMOLED_BLACK` / `DARK_SLATE`)
- `defaultVideoQuality`, `preferredAudioLanguage`, `preferredSubtitleLanguage`, `subtitleTextScale`, `subtitleStylePreset`
- `autoLaunchNativePlayer`
- `hasTmdbApiKey` (derived from build-time `BuildConfig.TMDB_API_KEY`; the key itself is never stored in DataStore or shown in the UI)
- `enabledPluginIds`, `pluginStateJson`, `disabledScraperIds`, Debrid API keys and preferred provider
- `searchHistory`, `tvSidebarHintSeen`
- `seriesAudioTrackPrefs`, `seriesSubtitleTrackPrefs` (per-series label maps, max 150 entries, keyed by `tmdb:<id>`/content id)
- Trakt app Client ID/Secret + OAuth tokens (user-supplied in Settings; never exported in backups)

---

## 25. Playback Progress and Continue Watching

**Status**: **Implemented**

- `NativeVideoPlayerScreen` periodically saves `(positionMs, durationMs)` via `StreamFlowViewModel.savePlaybackProgress` into `playback_progress` (`PlaybackProgressDao`).
- `StreamFlowUiState.continueWatching` exposes recent unfinished items for Home/Continue Watching resume.
- When launching a stream or page, `onLookupResumePosition` queries saved progress and seeks ExoPlayer if position >= 10s.

---

## 26. TV and Mobile Performance Optimization

**Status**: **Implemented**

- `DevicePerformanceDetector` detects low-RAM TVs (Hisense A71F: 2 GB RAM, Mali-470 MP GPU) and scales down Coil memory/disk caches; images stay ARGB_8888 on all devices (RGB565 removed in `v0.17.0` for picture quality).
- TMDB images use `w500` posters, `w1280` backdrops, `w780` stills, a screen-sized Details hero request, and 16:9 episode still sizing.
- `TvPerfCssBuilder` / `AdBlockFilter` strips heavy animations, blurs, and third-party ad/tracker requests in `LITE_WEB` mode.
- `ExoPlayer` uses bounded `DefaultLoadControl` (15s–30s on low-RAM TV).
- WebView is strictly destroyed before or when leaving `BrowserScreen` so WebView and ExoPlayer never decode simultaneously.
- `ui/theme/Motion.kt` gates screen transitions: a single-layer ~160 ms fade-in (`ExitTransition.None`) when `screenTransitions` is on, instant switching when off, and automatically off when Android animator scale is 0.
- Compose focus uses GPU-only `graphicsLayer` scaling/rings; release builds keep R8 shrinking and Baseline Profiles.

---

## 27. Security and API-Key Management

**Status**: **Implemented**

- `BrowserPolicy.isNavigationAllowed` restricts WebView navigation and M3U/subtitle URLs to `http://` and `https://` (blocks `intent://`, `file://`, `javascript:`, `market://`, `data:`).
- `allowFileAccess = false`, `allowContentAccess = false`, `setGeolocationEnabled(false)` on `WebView`.
- `RESOURCE_PROTECTED_MEDIA_ID` granted only on `https://` origins.
- TMDB API keys / v4 Bearer tokens are supplied at build time via `BuildConfig.TMDB_API_KEY` from gitignored `local.properties` (or the `TMDB_API_KEY` env var in CI) and are never hardcoded in source control or exposed in the UI (the UI only receives `hasTmdbApiKey`). Debrid keys remain user-entered per provider, masked in the UI, validated before saving, and never prepopulated into dialogs.
- Release builds require a stable signing key (`keystore.properties` or `STREAMFLOW_*` env vars) via the `verifyReleaseSigning` task; they never fall back to the debug keystore.
- Update APKs are validated against the release `.apk.sha256` asset and checked for installed package name + signing certificate match before launching installation (`UpdateIntegrity.kt`, `AppUpdateInstaller`).
- Backups exclude TMDB/Debrid/Trakt secrets, plugin runtime state, and auth tokens; imported URLs are validated through `UrlValidator`.

---

## 28. Build and Test Instructions

```powershell
# Run JVM unit tests
.\gradlew.bat testDebugUnitTest

# Run Android Lint
.\gradlew.bat lintDebug

# Build debug APK
.\gradlew.bat assembleDebug

# Build R8-shrunk release APK
.\gradlew.bat assembleRelease
```

Requires **JDK 17+**, Android SDK `compileSdk = 35`, `minSdk = 28`.

---

## 29. Existing Limitations

1. **External IMDb Indexing Service**: `ImdbCatalogSearchClient` supports direct IMDb ID lookup via TMDB `/find/{imdb_id}` and a documented external indexing API contract (`/titles/top`, `/titles/search`, `/titles/{imdbId}`), but no external IMDb indexing backend is bundled or deployed in this repository.
2. **Cross-Origin Embed Iframes**: Providers like VidSrc and SuperEmbed render inside cross-origin iframes; if they use MSE/`blob:` or do not expose direct `.m3u8`/`.mpd`/`.mp4` network requests, StreamFlow keeps playback inside WebView rather than forcing Media3.
3. **Hardware Verification**: Final validation on physical Hisense A71F hardware is pending.

---

## 30. Future Architecture Roadmap

1. **Optional External IMDb Indexer**: Deploy a lightweight external service ingesting IMDb `title.basics`, `title.ratings`, and `title.akas` TSVs for full offline-capable IMDb Top Rated & title browsing.
2. **Hisense A71F Hardware Sign-off**: Run full `docs/TESTING_STRATEGY.md` checklist and `dumpsys meminfo` profiling on Android 9 TV hardware for `v1.0.0` release.

---

## 31. Native Cloud Scrapers & Debrid (`integrations/scrapers/`, `integrations/debrid/`)

**Status**: **Implemented (Scraper Phases 1–3 — 17 active providers, Torrentio last-resort Debrid playback, provider manager, priority/retry orchestration)**

- `NativeScraper` interface (`ScraperModels.kt`): `id`, `name`, `description`, `budgetMs`, `getStreams(ScrapeRequest): List<ScraperResult>`.
- `ScraperProviderInfo` / `NativeScrapers.providerInfos(debridConfigured)`: exposes provider metadata (priority, anime-only, last-resort, requiresDebrid, availability) to the Sources Hub.
- Provider management UI (`SourcesHubScreen`): per-provider Enable/Disable toggles persisted in DataStore (`disabledScraperIds`) plus Debrid service cards/dialogs for Real-Debrid, Premiumize, and Torbox. Torrentio is shown as a last-resort provider gated on configured Debrid credentials; the first valid Debrid key auto-enables it and clearing the last key disables it again.
- `integrations/debrid/`:
  - `DebridModels.kt`: provider registry, `DebridConfig` (API keys + preferred provider), torrent/link models, and MIME mapping for video file extensions.
  - `DebridFileSelection.kt`: deterministic video file selection by filename, season/episode pattern, `fileIdx`, then largest playable video; ignores samples/subtitle/non-video entries when scanning.
  - `DebridResolver.kt`: validates keys and resolves cached torrents via Real-Debrid (`addMagnet` → select files → `unrestrict/link`), Premiumize (`transfer/directdl`), and Torbox (`createtorrent` + `mylist` + `requestdl`). Runs up to 4 candidates concurrently with 10s per-candidate timeout, 5-minute in-memory TTL cache, and best-effort Real-Debrid cleanup on failure.
- Debrid preferences: `debridApiKeys` (per-provider keys) and `preferredDebridProviderId` in `BrowserPreferences`, persisted in DataStore; `PreferencesRepository.setDebridApiKey` / `setPreferredDebridProvider`; `StreamFlowViewModel.saveDebridApiKey` validates before saving.
- `SourceResolver` orchestration parity: CNCVerse/HdHub priority tier held ahead of lower tiers (7s cap), empty retry-capable providers get one second attempt (max 4 at once, 10s first-round wait / 12s retry limit), streaming providers keep incremental updates, and last-resort providers run only when every regular source produced nothing.
- `ScraperHttp.kt`: shared OkHttp client with bounded response reads, method support for GET/POST/PUT/PATCH/DELETE, TMDB lookup directly against `api.themoviedb.org/3` using `BuildConfig.TMDB_API_KEY` (from gitignored `local.properties`), anime detection via `arm.haglund.dev`, `isVideo`/dead-host helpers.
- `HubSupport.kt` / `HlsProbe.kt`: HubCloud resolution, redirect verification, and HLS master-playlist probing.
- Providers (priority order): CNCVerse, HdHub, MovieBox, HDhub4u, 4KHDHub, VegaMovies, Hindmoviez, MoviesDrive, Punkflix, PurStream, 111477, MoveNerds, 4Movies, LMScript, DesiFlix, AnimeSalt, AniZone, Torrentio. Torrentio returns `infoHash`/`torrent://` sources; `NativeScrapers.resolveTorrentio` resolves top candidates through the active Debrid provider and preserves file MIME hints.
- `NativeScrapers.kt`: registers providers, shares cached TMDB/anime lookups across providers, gates anime-only providers for series, resolves Torrentio torrents via Debrid only when configured, and maps `ScraperResult` to `ResolvedStreamCandidate` (headers split into `refererUrl`/`originUrl`/`userAgent`/`cookieHeader`/`extraHeaders`, subtitles mapped, quality/format/provider scoring, MIME-aware format classification, non-HTTP URLs filtered).
- MIME-hint playback path: `ScraperResult.mimeType` → `ResolvedStreamCandidate.mimeType` → `PlaybackRequest.directStreamMimeType` → `DetectedMediaStream.mimeType` → `MediaItem.Builder.setMimeType`; `PlaybackCompatibilityChecker` and `DirectUrlPlaybackProvider` use the hint so extensionless Debrid links classify as MP4/WebM/MKV in Media3.
- `LocalNativeCatalogRepository` appends scraper providers to `SourceResolver` for movie/series content using the selected TMDB key and current `DebridConfig`; `extraHeaders`, `language`, and `size` flow through `PlaybackRequest` into Media3.
- Attribution: scraper and Debrid logic ported/adapted from Nuvio (GPLv3); plain HTTP/JSON/HTML parsing only, no DRM bypass. Review GPLv3 distribution obligations before public release.

---

### Plan 5 resolution hardening (working tree on top of `v0.17.2`)

- **Typed outcomes & health (`ProviderOutcome`, `ProviderHealthTracker`, `ScraperHttp`)**: providers return `Success` / `Empty` / `Timeout` / `HttpError` / `NetworkError` / `Skipped`; only timeout/network/HTTP 5xx/429 failures trip the half-open circuit breaker with backoff+jitter; `Empty` is neutral. `ScrapeErrorTracker` records transient errors from HTTP fetches. `ScraperHttp` uses fixed striped locks and bounded positive/negative TMDB/anime/probe caches, validates numeric TMDB IDs, exposes tri-state `probeVideoStatus()` (`ALIVE`/`DEAD`/`TRANSIENT`), async cancellable OkHttp fetches with bounded response reads, and `isAnimeTmdbOrNull()`.
- **Scheduling, probes & auto-play (`SourceResolver`, `SourceHealthProbe`, `StreamFlowViewModel`)**: `DevicePerformanceProfile` sets `scraperConcurrency` (`6` LOW_RAM / `10` STANDARD) and `pluginConcurrency` (`1` / `2`); regular/plugin/retry semaphores are separate; providers are ordered priority → regular → plugin → anime-only; lower-tier candidates publish immediately; retries only run for opt-in transient failures (bounded `2` at once, `10s` limit); duplicate URLs merge subtitles/headers. `SourceHealthProbe` keys by URL+headers, is bounded (`128` entries), treats `401/403/405/501` HEAD responses with Range-GET fallback, and treats `429/5xx` as unknown; preferred sources skip the top-8 probe pass and auto-play probes only the top 2 required candidates.
- **Caching & resolution sessions (`LocalNativeCatalogRepository`)**: persistent `ResolutionSession` objects with single-flight join and CAS-gated terminal emissions; bounded TTL cache (`24` entries; `5 min` normal, `2 min` Debrid, `30 s` empty); eviction/clear are synchronized with terminal cache inserts and cancel active sessions. `resolveScrapeRequest()` bounds IMDB→TMDB lookup to ~3.5 s with title/IMDB fallback.
- **Domain failover & Debrid (`HubSupport`, hub scrapers, `DebridResolver`)**: hub scrapers try up to two candidate bases per request; `SiteDomains.load()` is serialized/single-flight; `HubResolver.cache` has `64` entries and a `60 s` negative TTL; `deadHosts` applies to probe hosts; `DebridResolver` resolves torrent candidates progressively (first working link cancels the rest), caches negative results for `60 s`, and runs Real-Debrid cleanup on a background scope off the caller's critical path.
- **Addons & plugins**: `StremioAddonClient` uses async OkHttp calls (`6s` call timeout), bounded responses (`512 KB`), `15 min` manifest TTL with single-flight refresh, and typed outcomes. `PluginExecutionGate` runs plugin work on a disposable daemon worker (`30 s` QuickJS / `40 s` CloudStream under `35 s` / `45 s` provider budgets), keeps a timed-out plugin busy until its worker exits, and surfaces typed `PluginTimeoutException` / `PluginBusyException` / `PluginExecutionException` outcomes through `PluginManager`; overlapping runs of the same plugin are skipped as `plugin-busy`.

---

## 32. QuickJS and CloudStream Plugin Engine (`integrations/plugins/`)

**Status**: **Implemented (Scraper Phase 4 + Plan 5 hardening)**

- `PluginModels.kt` / `PluginStateCodec.kt`: plugin repository and descriptor models, install state, and persisted JSON state in DataStore (`pluginStateJson`); enabled plugin IDs are stored separately (`enabledPluginIds`, empty by default).
- `PluginManager.kt`: repository refresh, plugin install/remove, enable/disable coordination, file management, typed provider outcomes, in-flight busy guard, and bounded parallel provider execution (24 results per plugin; QuickJS `35s`, CloudStream `45s` provider budgets) integrated into `LocalNativeCatalogRepository` alongside native scrapers and addons.
- `QuickJsPluginRuntime.kt`: executes JavaScript plugins through QuickJS on a gated daemon worker with a native fetch/hash helper bridge, Jsoup-like element selectors, bounded response reads, and a 30-second execution timeout.
- `CloudStreamPluginRuntime.kt`: loads CloudStream `MainAPI` DEX plugins via `DexClassLoader` with read-only plugin files, cached API discovery, search/title/episode resolution, and a 40-second execution timeout.
- Execution timeouts, busy plugins, network/script errors, and empty results map to distinct `ProviderOutcome` values instead of collapsing to empty lists.
- Sources Hub plugin manager (`SourcesHubScreen`): browse plugin repositories, search plugins, install/enable/remove, and toggle execution; plugin updates re-download changed installed files.
- Compatibility shims for CloudStream library classes live under `app/src/main/java/com/lagradost/`.

---

## 33. Playback Engine Abstraction and Fallback Policy (`player/`)

**Status**: **Implemented (`v0.15.4` — Media3 1.9.0 + FFmpeg audio extension with VLC-first external handoff)**

- `NativePlaybackController.kt`: retained as the small controller interface, track models (`PlayerTrackItem`), `NativePlayerState` (including `errorDecisionState` and `compatibilityNotice`), and aspect modes consumed by `NativeVideoPlayerScreen`; this keeps the door open for a future engine without coupling the UI to ExoPlayer.
- `Media3PlaybackController.kt`: sole native engine, wrapping `Media3PlayerFactory`/ExoPlayer and mapping tracks, captions, speed, aspect, and progress into `NativePlayerState`; `onTracksChanged` runs `PlayerTrackCompatibility` and `onPlayerError` records the mapped `PlaybackDecisionState`.
- `PlayerTrackCompatibility.kt`: detects AC3/EAC3/DTS/DTS-HD/Dolby TrueHD/AC4 audio and ASS/SSA subtitles from Media3 track info and produces a human-readable compatibility notice.
- `libmpv` (`mpv-android-lib`), `MpvPlaybackController`, `StreamFlowMpvView`, `assets/cacert.pem`, and the `PlayerEngine` setting were removed in `v0.15.1` because the Media3-to-libmpv fallback crashed on the Hisense A71F and added substantial native size/RAM overhead.
- Fallback policy: on fatal Media3 errors, stay on the native error dialog. Unsupported-format errors prioritize **Open in VLC** when installed (or **Choose External App** otherwise), with Retry, Use Web Player (when available), Other App / External App, and Back to Site secondary; URL, title, and headers are forwarded to the external app. Compatibility warnings offer the same external handoff before playback fails.

---

## 34. Background Update Download & Ready State (`ui/components/AppUpdateDialog.kt`, `StreamFlowViewModel.kt`)

**Status**: **Implemented (`v0.17.0`)**

- Update download state/job lives in `StreamFlowViewModel`: `updateDownload: StateFlow<AppUpdateDownloadState>` (`Idle`, `Downloading(progress…)`, `ReadyToInstall`, `Error`), `startUpdateDownload()`, `cancelUpdateDownload()`, `installReadyUpdate()`, and `dismissUpdateDialog()`.
- Hiding the dialog during download calls `dismissUpdateDialog()`; it hides the popup without cancelling the background download job.
- On completion the state becomes `ReadyToInstall`; it does not auto-launch the installer. The dialog prompts **Install APK** / **Later** (focus follows the new primary action across state transitions).
- **Later** keeps the verified download ready, dismisses the dialog, and shows notification dots on the Settings destination/tab and the **Check for Updates** row; mobile also posts a ready notification. Re-running **Check for Updates** reopens the dialog in the ready-to-install state, which also survives the existing manual check path without clearing it while the version is current.
- `AppUpdateInstaller` downloads on `Dispatchers.IO`, fetches/validates the sibling `.apk.sha256` asset when present, and verifies the downloaded APK package + signing certificate match the installed app before install.

---

## 35. Backup & Restore (`core/backup/`)

**Status**: **Implemented (`v0.17.0`)**

- Versioned JSON format (`streamflow-backup`, `CURRENT_VERSION = 1`, max 5 MB) implemented by `BackupCodec`/`BackupModels`; `BackupRepository` exports/imports websites, watchlist, native sources, history, playback progress, and safe preferences.
- Secrets (TMDB/Debrid/Trakt), plugin runtime state, and auth tokens are never exported. Imports validate website/playlist URLs with `UrlValidator`, trim/limit fields, count imported/skipped entries, and prune old rows.
- Settings export/import uses SAF (`CreateDocument`/`OpenDocument`) through `BackupFileActions`; file I/O and repository work run off the main thread; successful restore refreshes the catalog and Watch Next row.

---

## 36. Local Subtitles & Per-Series Track Memory (`player/`)

**Status**: **Implemented (`v0.17.0`)**

- Player Captions dialog offers local subtitle import via SAF `OpenDocument`; files are size-capped (5 MB), MIME-sniffed (VTT/SSA/TTML/SRT), cached under `cacheDir/local_subtitles/`, and attached by re-setting the `MediaItem` with `LocalSubtitleConfig` (`NativePlaybackController.addLocalSubtitle`).
- Selected audio/subtitle track labels are stored per series (`seriesAudioTrackPrefs`/`seriesSubtitleTrackPrefs`) and auto-applied on the next episode (`Media3PlaybackController` constructor labels + `setSeriesTrackPreference`).

---

## 37. Provider Health Circuit Breaker (`playback/ProviderHealthTracker.kt`)

**Status**: **Implemented (`v0.17.0`)**

- Tracks consecutive failures/timeouts per provider; after 3 consecutive failures the provider is skipped for a 2-minute cooldown (half-open retry after expiry). `SourceResolver` owns a default tracker and reports success/failure per provider.

---

## 38. Trakt Integration (`integrations/trakt/`)

**Status**: **Implemented (`v0.17.0`)**

- Device-code OAuth: `TraktClient` (suspend, via shared `ScraperHttp`) requests a device code, polls for tokens, and refreshes tokens; user supplies their own Trakt API app `client_id`/`client_secret` in Settings.
- Credentials/tokens exist only in DataStore and are excluded from backups. Settings shows status plus Connect/Disconnect and a device-code dialog (`TraktConnectionDialog`).
- `TraktManager.scrobble` sends start/pause/stop scrobble events on native playback progress (throttled to one start per 45 s; token refresh window 5 min), best-effort and never blocking playback. Watch Next publishes up to 12 Continue Watching/Up Next entries to the TV system row (`WatchNextPublisher`, `WRITE_EPG_DATA`), syncing after progress changes, removals, and history clear; failures are ignored.

---

## 39. Up Next Progression & TV Polish (`v0.17.0`)

- Room v5 migration (`MIGRATION_4_5`) adds `is_next_episode`, `tmdbId`, `seasonNumber`, `episodeNumber` to `playback_progress`.
- Finishing a series episode at >= 94% deletes the finished row and inserts a queued next-episode Continue Watching card using the canonical `canonicalProgressKey()` for the next season/episode (e.g. `streamflow://native/series-<tmdb>/s1e2`).
- TV first launch shows a dismissible sidebar hint; `FeaturedSpotlightRow` is compact; Studio/Apple TV style channel cards and compact rows remain intact.
