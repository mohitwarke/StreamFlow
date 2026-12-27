# StreamFlow — Repository Architecture

> **Status Snapshot**: Reflects StreamFlow `v0.11.3` (`versionCode = 24`).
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
| **Language** | Kotlin | `2.0.21` (JVM 17 target) | Implemented |
| **Build System** | Gradle Kotlin DSL + Version Catalog | AGP `8.7.3`, KSP `2.0.21-1.0.28` | Implemented |
| **UI Framework** | Jetpack Compose | BOM `2024.12.01`, Material 3, `androidx.tv:tv-material:1.0.0` | Implemented |
| **Navigation** | Navigation Compose | `2.8.5` | Implemented |
| **Media Player** | AndroidX Media3 (ExoPlayer, HLS, DASH, UI) | `1.5.1` | Implemented |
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
│       │       │   └── providers/         # TmdbCatalogClient, OpenCatalogSourceAdapter, M3uPlaylistParser
│       │       ├── player/                # NativeVideoPlayerScreen (Media3 ExoPlayer)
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
   - `DevicePerformanceProfile` via `DevicePerformanceDetector.detect(this)` (inspects RAM/GPU tier to scale Coil memory/disk cache and enable `allowRgb565` on low-RAM TVs).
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

Both `TvAppRoot` and `MobileAppRoot` share `StreamFlowDestination` routes:
- `HOME` (`home`)
- `DISCOVER` (`discover`)
- `LIBRARY` (`library` / Websites)
- `FAVORITES` (`favorites`)
- `HISTORY` (`history`)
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

**Status**: **Implemented (TMDB + VidSrc Feeds + IMDb Client + Open Cinema + M3U + CatalogMerger)**

`LocalNativeCatalogRepository.loadCatalog(sources, tmdbApiKey)` aggregates:
1. **TMDB** (`TmdbCatalogClient.fetchDiscoverRows(tmdbApiKey)`) — Trending Today, Popular Movies, Top Rated Movies, Popular TV Shows.
2. **VidSrc Catalogue Feeds** (`VidSrcCatalogClient` via `CatalogProviderRegistry`) — Latest Movies, Recently Added Movies, Latest TV Shows, Latest Episodes (with bounded page cache & TMDB enrichment).
3. **IMDb Catalogue Provider** (`ImdbCatalogRepository` / `ImdbCatalogSearchClient`) — External indexer contract + direct IMDb ID lookup via TMDB `/find/{imdb_id}`.
4. **Open Cinema** (`OpenCatalogSourceAdapter`) — built-in Creative Commons / open adaptive HLS test streams.
5. **User M3U Playlists** (`M3uPlaylistParser`) — bounded up to 750,000 chars / 300 items per playlist.
6. **Merging & Deduplication** (`CatalogMerger.mergeByCategory`) — uses `ContentIdentityMatcher` to merge metadata across providers without dropping partial results when any provider fails.

```mermaid
flowchart TD
    NCR[LocalNativeCatalogRepository.loadCatalog] --> TMDB[TmdbCatalogClient]
    NCR --> VIDSRC[VidSrcCatalogClient]
    NCR --> IMDB[ImdbCatalogRepository]
    NCR --> OPEN[OpenCatalogSourceAdapter]
    NCR --> M3U[M3uPlaylistParser]
    TMDB --> MERGE[CatalogMerger]
    VIDSRC --> MERGE
    IMDB --> MERGE
    OPEN --> MERGE
    M3U --> MERGE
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

## 17. Media3 Native Playback Workflow

**Status**: **Implemented (`Media3PlayerFactory` + `PlayerErrorMapper` + `NativeVideoPlayerScreen`)**

- `Media3PlayerFactory` builds `ExoPlayer` with `DefaultHttpDataSource.Factory` (forwarding `Referer`, `Origin`, `Cookie`, and `User-Agent`), sidecar `SubtitleConfiguration`s, and bounded `DefaultLoadControl` (12s min, 30s max, 1s playback, 2s rebuffer) tuned for 2 GB RAM Android TVs.
- `PlayerErrorMapper` classifies `PlaybackException` into DRM/protected, unsupported codec/format, or network errors and offers WebView / External Player fallback.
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
- Presents a high-contrast custom picker dialog (works reliably on Android TV without system chooser issues) prioritizing VLC, MX Player, and Nova Video Player.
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
- `blockPopups`, `clearCacheOnExit`, `tvPerformanceMode`, `lowRenderMode`
- `themeMode` (`AMOLED_BLACK` / `DARK_SLATE`)
- `defaultVideoQuality`, `preferredAudioLanguage`, `preferredSubtitleLanguage`, `subtitleTextScale`, `subtitleStylePreset`
- `autoLaunchNativePlayer`
- `tmdbApiKey` (local-only, never committed to source control)

---

## 25. Playback Progress and Continue Watching

**Status**: **Implemented**

- `NativeVideoPlayerScreen` periodically saves `(positionMs, durationMs)` via `StreamFlowViewModel.savePlaybackProgress` into `playback_progress` (`PlaybackProgressDao`).
- `StreamFlowUiState.continueWatching` exposes recent unfinished items for Home/Continue Watching resume.
- When launching a stream or page, `onLookupResumePosition` queries saved progress and seeks ExoPlayer if position >= 10s.

---

## 26. TV and Mobile Performance Optimization

**Status**: **Implemented**

- `DevicePerformanceDetector` detects low-RAM TVs (Hisense A71F: 2 GB RAM, Mali-470 MP GPU) and scales down Coil memory/disk caches + enables RGB565.
- `TvPerfCssBuilder` / `AdBlockFilter` strips heavy animations, blurs, and third-party ad/tracker requests in `LITE_WEB` mode.
- `ExoPlayer` uses bounded `DefaultLoadControl` (15s–30s on low-RAM TV).
- WebView is strictly destroyed before or when leaving `BrowserScreen` so WebView and ExoPlayer never decode simultaneously.

---

## 27. Security and API-Key Management

**Status**: **Implemented**

- `BrowserPolicy.isNavigationAllowed` restricts WebView navigation and M3U/subtitle URLs to `http://` and `https://` (blocks `intent://`, `file://`, `javascript:`, `market://`, `data:`).
- `allowFileAccess = false`, `allowContentAccess = false`, `setGeolocationEnabled(false)` on `WebView`.
- `RESOURCE_PROTECTED_MEDIA_ID` granted only on `https://` origins.
- TMDB API keys / v4 Bearer tokens are stored locally in DataStore via `TmdbApiKeyDialog` and never hardcoded in source control.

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
