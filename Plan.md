# StreamFlow — Living Plan

_Last updated: 2027-01-01 (source-provider audit hardening; UI motion pass, Play-button quality badge while loading, larger Details related posters, high-refresh phone UI, adaptive skeleton shimmer, mobile-first Hero/poster sizing, 111477 placeholder filter)_

This is the concise source of truth for current priorities. Historical release notes and
detailed handoff context live in `AGENTS.md`.

## Current Status

- **Latest release:** `v0.17.4` (`versionCode = 49`) — universal Android TV + smartphone APK,
  `minSdk = 28`, `compileSdk = 36`, JDK 17+.
- **Unreleased working tree:**
  - **Source-provider audit hardening (2027-01-01):**
    - **Shared helpers**: `HlsProbe.resolveHlsUrl` resolves protocol-relative `//`, root-relative, and root/no-trailing-slash bases with URI semantics; `HubSupport.titleMatches` ignores numeric title tokens when checking release years and accepts any candidate year within ±1 (fixes `1917 (2019)`); `HubSupport.verifyAndMap` sorts candidates by quality and bounds total probing via new optional `ScraperConcurrency.parallelUntil(overallTimeoutMs)` that returns partial verified results; `ScraperHttp` accepts extensionless `#EXTM3U`/`<MPD` bodies under `application/octet-stream`; `SourceHealthProbe` cache keys include `originUrl`/`userAgent` and `Origin`/`User-Agent` headers.
    - **Providers**: `HdHub` probing is bounded to 10 s / 6 verified links (max 48 candidates); `MovieBox` waits for the original-language index and bounds language fan-out to 16 s; `VegaMovies` falls through to fallback domains when a domain yields no verified links; `AnimeSalt` no longer marks a base dead on a plain title miss and carries its RAVOK cookie/effective headers through HLS probing and results; `PurStream` bare `Multi` emits `Multi-Audio`; `FourMovies`/`LmScript`/`DesiFlix` URL/type checks are case-insensitive and ignore query strings; `111477`, `4Movies`, `LMScript`, `MoveNerds`, `Punkflix`, `PurStream`, and `VidRock` record timeout diagnostics via `markScrapeFailure(..., timeout = true)`.
    - **Audit non-change**: `DetectedSubtitleTrack` keeps using `Media3PlayerFactory`'s same-origin header inheritance / cross-origin clean UA-only routing; known scraper subtitle headers are compatible, so no subtitle-header model change was needed.
    - **Tests**: added `HubSupportTest` (numeric titles/years), `ScraperConcurrencyTest` (overall timeout partial results/early stop), `HlsProbeTest` URL resolution cases, `ScraperHttpReliabilityTest` extensionless octet-stream HLS, and `StreamScoringAndHealthTest` Origin/UA health isolation.
  - **UI motion, Play-button quality & larger Details posters (2027-01-01):**
    - **Play button keeps quality while loading** (`PlayButtonUi.kt`, `NativeContentDetailsScreen.kt`,
      `UniversalControls.kt`): one pure `buildPlayButtonContent` state builder replaces the separate
      TV/compact label chains. Label stays `Play` / `Play S1E1`; the best discovered quality renders
      as a badge in every phase (finding, checking, verifying, ready) and upgrades as better sources
      arrive; status carries progress + `Skip`, `Verifying…`, or ready `Multi-Audio`; a spinner
      replaces the play icon while busy. Compact phone drops Multi-Audio/long status first but never
      the quality badge. Tapping while pending still skips. Tests: `PlayButtonUiTest` (9).
    - **Larger "You May Also Like" posters inside the Details content menu**: TV grid 6 → 5 columns
      (~165 dp cards), phone grid 3 → 2 columns (~159 dp cards), with matching Coil decode sizes and
      loading placeholders.
    - **Motion polish**: spring press release (`pressScale` — critically damped on TV, subtle
      overshoot on phones); Watchlist icon pop via `UniversalIconButton(popKey)`; Details hero
      arrival (TV 150 ms alpha fade, phone 230 ms alpha + 1.018×→1.0 settle, GPU-only, respects
      reduced-motion/screen transitions); adaptive loading skeleton (`ui/components/Skeleton.kt`) —
      one gradient sweep per box on phones, cheap alpha pulse on TV, static when transitions are off.
      True shared-element poster morph was intentionally deferred (overlay navigation architecture and
      peak-memory risk on 2 GB TV).
    - **High-refresh phone UI** (`UiRefreshRatePolicy.kt`, `MainActivity.kt`): on phones, requests the
      highest supported display mode above 60 Hz up to 120 Hz via `preferredRefreshRate`, skipped on
      TV and battery saver, cleared in `onStop`. Tests: `UiRefreshRatePolicyTest` (3).
    - **Mobile-first Hero & content-menu sizing** (`DiscoverComponents.kt`, `NativeDiscoverScreen.kt`,
      `SearchScreen.kt`): mobile Discover Hero grows from 38% (230-300 dp) to ~50% viewport height
      capped at 400 dp (min 230 dp) with a 960×640 decode cap; TV Hero stays ~50% capped at 290 dp
      and 1280×720. Shared `heroBannerHeight` keeps Hero and Hero skeleton identical. Discover/Search
      poster width increases to 130 dp mobile / 154 dp TV with matching decode, prefetch, and
      placeholder sizes. Tests: `DiscoverHeroSizingTest` (2).
    - **111477 "Spammy IP" placeholder filter** (`Addon111477Scraper.kt`): a live all-provider probe
      found 111477 returning only `⛔ Spammy IP — st.111477.xyz/slowdown` for this datacenter/VPN IP
      (StreamFlow parser and upstream references were identical, so this was upstream anti-abuse,
      not a local regression). The scraper now rejects `spammy ip` titles and `/slowdown` links
      (including `/slowdown` in titles); if only placeholders remain it returns no streams and records diagnostic
      `111477 rate-limited this connection`, so the fake MKV item never appears as a source. Added
      injectable base URL/TMDB resolver for tests + `Addon111477ScraperTest` (3).
    - **Merged provider attribution** (`AddonModels.kt`, `SourceResolver.kt`, `DetailsComponents.kt`,
      `NativeVideoPlayerScreen.kt`): duplicate URLs merged across providers now retain secondary
      provider names (`ResolvedStreamCandidate.mergedSourceNames` / `displaySourceName`, e.g.
      `VidRock + MoveNerds`) in Sources and the player source picker. Live investigation of
      `Once Upon a Deadpool` (TMDB `567604`) found MoveNerds' API returned only the same
      `vedge.cursed.st` HLS URL as VidRock, so duplicate-URL merging kept higher-priority VidRock
      and hid MoveNerds. MoveNerds is registered and healthy (`3 links · 3.7s` on Dune: Part Two in
      Sources Hub); `SourceResolverTest` asserts merged attribution. Phone emulator recheck (2027-01-01):
      `Once Upon a Deadpool` Sources now shows `VidRock + MoveNerds` on the merged 720p HLS row.
  - **Follow-up provider/UX cleanup:**
    - **NetMirror disabled** in `NativeScrapers.defaultProviders` (CDN currently returns an
      anti-abuse "too much traffic" placeholder); `NetMirrorScraper.kt` and its tests remain.
      Registry is now 23 entries = 22 active native scrapers + Torrentio; `NativeScrapersTest`
      updated accordingly.
    - **VidNest is first** in `EmbedProviderRegistry.providers` (`VidNest`, `VIDsrc`, `SuperEmbed`)
      and is therefore the default movie/series Web Player. The Web Embed **Websites** fallback
      section and its `savedWebsites`/`onOpenWebsite` plumbing were removed from the Sources
      drawer/screen and roots (`DetailsComponents`, `NativeContentDetailsScreen`, `TvAppRoot`,
      `MobileAppRoot`); saved websites stay in Library/Websites.
    - **Smooth press feedback everywhere**: `pressScale`/`pressFeedback` in `TvFocus.kt` dip custom
      controls (`0.94-0.98`, 90 ms press / 220 ms `AppleTvEaseOut` release) on GPU only. TV D-pad
      OK/Enter/NumPad/Space key events are tracked explicitly until KeyUp/focus loss, so remote
      presses dip too. Migrated `tvClickable`, raw `clickable`/`combinedClickable` buttons/cards/
      rows/pills across TV, mobile, Discover, Details, player, settings, history, and websites;
      interaction/clickable modifiers sit before `.clip/.background/.border` so the whole control
      scales. Scrim-dismiss and fullscreen gesture surfaces stay unanimated; browser Material
      `IconButton` ripples remain.
    - **Sources Hub diagnostics/UI**: Web Players copy lists VidNest first; scraper cards show
      full-width 2-line health details below title/description (no `Unable to res...` squeeze
      beside Disable); header actions are compact on phones; the header explains `Network Error`
      (DNS/blocked/connection failure) vs `Timed Out` (no answer within budget) and that probes
      never disable providers or affect playback health. Timeout rows show meaningful detail +
      latency. `ScraperHttp.fetch` now marks per-request `SocketTimeoutException`/timeout messages
      as `lastTimeout` with `Request timed out`, so timeouts classify as `Timed Out` instead of
      `Network Error`; added `perRequestSocketTimeoutIsClassifiedAsTimeoutOutcome`.
  - Mobile Details action row: compact single-row TV-style layout (`compact = true` on
    `UniversalActionButton`: `36 dp` pills, `12 sp` labels, `16 dp` icons; fixed `36 dp` icon
    circles for Watchlist/Trailer/Info; compact Play labels such as `Play` / `Play S1E1`; `3 dp`
    spacing plus a horizontal-scroll safety net). TV keeps its `44 dp` buttons / `10 dp` spacing
    unchanged. Verified at 360 dp with `Sources (11)` and `Sources (18)`.
  - Browser-launched native playback (websites + embeds) now auto-falls back to the web player
    on hard errors (after backup-candidate failover), unsupported streams, and audio-only /
    black-screen playback (`PlayerFallbackPolicy`); TV embed fallback restores Pointer Mode.
    Direct Details playback keeps its error dialog because no web page is behind it.
  - TV Discover thumbnail scrolling: viewport-aware bidirectional Coil prefetch (visible rows ±1,
    first 8 posters) plus a fixed `190 ms` bring-into-view tween replacing the default spring.
  - Native content sources: added `VidRockScraper` (TMDB JSON server lanes + local AES-256-GCM
    URL decrypt → multi-server HLS up to 1080p with VidRock Referer/Origin) and
    `KickAssAnimeScraper` (anime-only JSON search/show/episodes → CatStream player HTML →
    current `bl.krussdomi.com/playlist/.../master.m3u8` HLS with legacy `hls.krussdomi.com`
    fallback, season-aware title matching, audio-language/resolution master parsing, krussdomi
    Referer/Origin), plus backup providers `VidLinkScraper` (enc-dec token with helper
    Referer/Origin + one retry → VidLink direct MP4/HLS qualities + captions, `okhttp/4.12.0`
    media UA, helper/API stage details, `28 s` budget) and `AniKageScraper`
    (anime-only JSON API → `og.bakayaro.live` HLS via sub/dub source tokens + VTT subtitles,
    `Origin`/`Referer` required, `32 s` budget, short-lived stage caches + stage details) and
    `NetMirrorScraper` (disabled in the default registry; retained code/tests - multi-OTT NewTV API `tv.imgcdn.kim/newtv`, three parallel `Ott` lanes -
    Netflix/Prime Video/Hotstar — `search.php` → `post.php` → paged `episodes.php` →
    `player.php` direct HLS masters with CDN-enforced Referer/Origin; known roots (real search
    probe, network-failed hosts blacklisted) race against `checknewtv.php` token discovery in
    parallel, so a cold/hanging `urls.json` load or dead known roots cannot starve discovery; the
    cached root is reused until a scrape proves every lane unreachable (retry pick uses the
    remaining deadline, so it cannot overrun the 24 s inner budget). Added `ArchiveOrgScraper`
    (Internet Archive `feature_films` catalog, movies only, `18 s` budget): cached title search +
    item metadata, skips dark/private/restricted/lending items, ranks direct MP4/WebM/OGV/M4V
    files by resolution/original/size with sidecar VTT/SRT subtitles, and normalizes number words
    (`Five Fingers` ↔ `5 Fingers`). Added `MegaPlayScraper` (anime-only, TMDB/prefixed tracker IDs
    via ARM → `megaplay.buzz` file/source lookup → local AES-256-CBC decrypt of `enc` payload with
    enc-dec fallback, sub/dub HLS + subtitle tracks, 24 s budget; unit-tested, live playback
    pending). Registered in `NativeScrapers` (**23 active native scrapers
    + Torrentio**, 24 total; NetMirror commented out, Internet Archive before Torrentio, MegaPlay
    anime-only) and surfaced automatically in Sources Hub; shared HLS master helpers live in
    `HlsProbe.kt`, caption language codes in `ScraperLanguage.kt`. Reliability: `ScrapeErrorTracker`
    records stage detail/timeout/HTTP/network marks and clears stale marks after retry success.
    - **VidLink quality merge:** always inspects and merges `stream.playlist` HLS alongside direct
      `stream.qualities`, so a 360p direct file cannot mask a 1080p HLS source; dead/4xx playlist
      masters are skipped cleanly.
    - **Anime-only gate fix:** `ScraperHttp.isAnimeTmdbOrNull` classifies arm entries by `media`
      (`MOVIE`/`FILM` vs TV) instead of season presence, with a bounded TMDB fallback (Japanese
      `Animation` via `original_language=ja` or `origin_country=JP`) and a `6 s` anime lookup
      budget in `NativeScrapers`. Fixes series with `media=TV` and no season (e.g. One Piece
      TMDB `37854`) being skipped as non-anime.
  - Catalog search (`CatalogSearch`, `DiscoverCatalogLogic`, `SearchScreen`, `TmdbCatalogClient`,
    `NativeCatalogRepository`): shared normalization (case, punctuation, diacritics, whitespace),
    anime/series/movie intent queries (including combined `anime series` / `anime movies`), and
    genre aliases; Discover applies the selected type filter to remote TMDB results; repository
    routes genre queries through `fetchCategoryCatalogResult` with content-type filters and type
    queries through new `fetchTypeBrowse`.
  - Sources Hub health & direct smoke probes: the production resolver now shares
    `ProviderHealthTracker.shared`; every scraper card shows a separate health badge/detail
    (`Not Tested`, `Healthy`, `No Results`, `Skipped`, `Timed Out`, `HTTP Error`,
    `Network Error`, `Cooling Down`) with latency, link count, or skip/error reason, independent
    of the Active/Disable toggle; Overview reports healthy/tested counts. Dead/no-result
    providers are flagged only, never auto-disabled or hidden. Opening Sources Hub auto-runs one
    cached direct smoke-probe pass per session with progressive `Checking…` rows; header Refresh
    forces a fresh pass (`bypassCache = true`). `ScraperProbeRunner` probes each real scraper
    chain on fixed targets (`Dune: Part Two (2024)` TMDB `693134`, anime-only
    `Jujutsu Kaisen S01E01 (2020)` TMDB `95479`, Internet Archive `5 Fingers (1952)` TMDB
    `59087`) at concurrency `4`; Torrentio without Debrid reports `Skipped`/`Debrid not
    configured`, with Debrid it resolves normally. Probe results call only `recordDiagnostic`;
    they never mutate breaker/half-open state, and `refreshAllSources()` uses
    `ProviderHealthTracker.clearDiagnostics()` so breaker state survives diagnostic resets.
  - Live multi-provider probe (JVM, 2027-01-01): high-quality-capable sources are
    `CNCVerse` (4K/1080p/720p/480p/Auto), `HdHub` (4K/1080p/720p), `Punkflix` (2160p),
    `Hdhub4u` (1080p), `VidRock` (1080p), `NetMirror` (1080p), `MoviesDrive` (1080p),
    `MoveNerds` (1080p), `DesiFlix` (1080p/720p/480p/360p), `KickAssAnime` (1080p),
    `AniKage` (1080p), and `Internet Archive` (1080p top). For the fixed targets, `MovieBox`
    is inconclusive in JVM (Android `Base64` stub), `VidLink` times out, `AniZone` fails while
    `anizone.to` is offline (DNS does not resolve), and `4KHDHub`, `VegaMovies`, `Hindmoviez`,
    `PurStream`, `4Movies`, `LmScript`, and `AnimeSalt` return no results. `CNCVerse` needed a
    sequential retry; under concurrency it hit HTTP 429 (now mitigated by staggered provider
    starts, pending re-measurement).
  - **AniZone native scraper upgrade** (`AniZoneScraper.kt`, `AniZoneScraperTest.kt`): replaced the
    season-1-only exact-match scraper with the upstream plugin flow, ported to plain Kotlin HTTP.
    Resolves numeric TMDB ids (and prefixed `kitsu:/anilist:/mal:` ids) through ARM `themoviedb` /
    `ids`; supports movies (`MOVIE`/`FILM`) and TV/ONA, explicit `themoviedb-season`, or the S-th
    TV/ONA entry sorted by tracker id when ARM files every cour under season 1. Fetches
    titles/year from AniList GraphQL with Kitsu REST fallback, searches `anizone.to/anime` with up
    to 4 title/season-stripped queries, matches aliases exactly (preferring matching `start_year`)
    then accepts year-matched base-title prefixes (`Jujutsu Kaisen` → `Jujutsu Kaisen (2023)`),
    filters movie entries for film requests, and parses `items: JSON.parse('…')` /
    `vidstackPlayer(JSON.parse('…'))` with robust JS-string unescaping (`\/`, `\uXXXX`, `\xXX`).
    Deduplicates sidecar subtitles with language codes and English-first ordering; probes the HLS
    master via `parseHlsMaster` for real quality (`Auto` fallback) and audio languages
    (`Japanese` fallback, Multi-audio label when 2+ known); playback sends only the browser
    User-Agent (no Referer/Origin). Bounded lookup caches honor `bypassCache`; stage failure
    details (`arm`, `titles`, `search`, `episode`) are surfaced while legitimate no-match stays
    neutral. `anizone.to` itself did not resolve on 2027-01-01 (external directory marks it
    offline); ARM, AniList, and Kitsu endpoints were live-checked, and full playback validation
    waits for the site/domain to return.
  - **Staggered `SourceResolver` launch** (`SourceResolver.kt`, `SourceResolverTest.kt`): regular
    providers now wait `index * 30 ms` (sorted priority order, delay outside each provider's
    timeout budget, configurable via `providerStaggerMs`) before starting, reducing burst rate
    limits such as CNCVerse HTTP 429 observed under parallel launches.
  - **Third-party notices**: added `THIRD_PARTY_NOTICES.md` covering upstream GPLv3 references,
    cb-providers, and CloudStream compatibility attribution (GPLv3 references).
  - Media3 MIME normalization: `Media3PlayerFactory` now maps common HLS/DASH/SmoothStreaming
    MIME aliases (e.g. `application/vnd.apple.mpegurl`) to Media3's exact `MimeTypes` constants
    via the new `Media3MimeTypes` helper, so HLS manifests are no longer routed to progressive
    extractors (`UnrecognizedInputFormatException` / `NoDeclaredBrand`).
  - NetMirror HLS subtitle metadata: `parseHlsMaster` counts `#EXT-X-MEDIA:TYPE=SUBTITLES`
    renditions; NetMirror copies the count into `ScraperResult` / `ResolvedStreamCandidate`, and
    `StreamScoring.capabilityTags` surfaces `CC (N)`. Subtitle renditions stay consumed
    natively by Media3 HLS (no duplicate sidecar tracks).
  - Sources Hub smoke probes: `ScraperProbeRunner` now runs scraper probes on
    `Dispatchers.Default` (and `probe` wraps the single call), avoiding main-thread network
    calls (`NetworkOnMainThreadException`).
  - Cleanup: removed unused `AddonJsonParser.computeScore`; suppressed the pre-existing
    `DexFile.entries()/close()` deprecation warning in `CloudStreamPluginRuntime` to keep Kotlin
    compilation warning-free.
  - Docs: added `docs/SCRAPER_GUIDE.md`, updated `AGENTS.md` / `docs/ARCHITECTURE.md`, and kept
    this concise living plan current.
- **Verification (JVM/build):** `testDebugUnitTest` passes **265 tests / 58 suites** (including
  `PlayButtonUiTest` (9), `UiRefreshRatePolicyTest` (3), `DiscoverHeroSizingTest` (2),
  `Addon111477ScraperTest` (3), `HubSupportTest` (3), `ScraperConcurrencyTest` (2), the follow-up
  `perRequestSocketTimeoutIsClassifiedAsTimeoutOutcome`, extensionless octet-stream HLS block,
  Origin/UA health isolation, updated `NativeScrapersTest` 23-entry
  registry assertions, `VidRockScraperTest`, `KickAssAnimeScraperTest`, `VidLinkScraperTest`,
  `AniKageScraperTest`, `AniZoneScraperTest`, `ArchiveOrgScraperTest`, `NetMirrorScraperTest`,
  `ScraperHttpAnimeTest`, `CatalogSearchTest`, `SourceResolverTest` stagger test, and extended
  `DiscoverCatalogLogicTest` / `ProviderHealthTrackerTest`); `lintDebug` reports 0 errors / 33
  pre-existing warnings; `assembleDebug` succeeds with 0 Kotlin warnings (`versionName = 0.17.4`,
  `versionCode = 49`). The pre-existing flaky `kotlinx.coroutines.test.UncaughtExceptionsBeforeTest`
  (leftover `Dispatchers.Main` work) occasionally surfaces in `NativeScrapersTest` or
  `DebridResolverTest`; this pass hit it twice and both full reruns/class reruns passed. Latest
  UI/motion changes are compile/unit/lint verified, and the phone emulator (411 dp) confirmed the
  compact `Play 1080p` loading button plus the 2-column larger Details posters; no TV/device pass
  yet for 360 dp Play row fit, mobile Hero/poster bump, TV D-pad focus, shimmer, or a real
  90/120 Hz panel. Live plain-HTTP probes (2026-12-31)
  confirmed VidRock Dune Part Two + Breaking Bad, KickAssAnime Jujutsu Kaisen S02E01 + Your Name,
  and AniKage API/proxy sub+dub sources; fresh VidLink API calls are currently blocked by
  Cloudflare 403 from this network. NetMirror's full plain-HTTP chain (all three OTT lanes,
  movie + series, master → variant → segment with Referer) was live-verified 2027-01-01.
  Internet Archive protocol (feature_films search, metadata, direct MP4/OGV with
  `Accept-Ranges`) was live-verified over plain HTTP; on 2027-01-01 the updated scraper path
  returned 4 direct `5 Fingers (1952)` MP4/OGV links (`1080p` first, `360p`/`240p` from the
  normalized `FiveFingers` item). For AniZone, ARM `/themoviedb`, AniList GraphQL, and Kitsu REST
  responded live on 2027-01-01, while `anizone.to` itself does not resolve (directory listing
  marks it offline), so end-to-end AniZone playback is pending the site's return. On-device
  playback is still pending for VidRock, KickAssAnime, VidLink, and Internet Archive; NetMirror
  playback start and native HLS subtitle selection were verified on the emulator (see below),
  while live real-content verification is pending after NetMirror's CDN temporarily served an
  anti-abuse placeholder clip following repeated probes.
- **Verification (emulator, 2027-01-01):** Android 14 phone emulator (360 dp width) passed:
  compact single-row TV-style Details actions (`Play S1E1`, `Sources (11)`/`Sources (18)`, plus
  36 dp Watchlist/Trailer/Info icon circles) fully visible for movie/series; mixed-case search
  `AnImE`, `OnE PiEcE`, `SeRiEs`; One Piece S1E1 resolved AniKage **6 links (4K HLS)** shown in
  the Sources drawer. Sources Hub direct auto-probe pass (2027-01-01, after `ScraperProbeRunner`
  dispatcher fix, before NetMirror was disabled; 23 entries now) showed progressive
  `Checking 24 → 14 → 7 providers…` state, completed at
  `3/23 healthy` over a slow emulator link (`ping` RTT ≈ 1.9 s; many providers hit their 10–28 s
  timeouts/network errors, so this run is an orchestration/UI pass, not a provider health
  verdict), with `CNCVerse · Healthy · 20 links · 18.0s`, `HdHub · Timed Out`, `Torrentio ·
  Skipped · Debrid not configured`, the Internet Archive row present (timed out at 17 s on this
  link), and the upgraded AniZone row visible (timed out at the old 3.5 s ARM timeout on this
  slow link; request timeouts raised to 6 s afterwards). Earlier Sources Hub badges observed:
  `HTTP Error · HTTP 429 · 1.8s`, `No Results · 0 links · 3.4s`, `AniKage Healthy · 6 links ·
  10.0s`, overview `5/21 healthy` before the Archive/probe additions. Earlier same phone
  confirmed browser hard-error auto-fallback (local HTTPS 404 `.mp4` → native ExoPlayer attempt →
  web fallback notice after ~1 s). NetMirror Breaking Bad S01E01 started in ExoPlayer after MIME
  normalization and exposed 32 native HLS subtitle renditions (`CC: Off (32)` → `CC: Spanish (32)`);
  the CDN video variant was an anti-abuse placeholder at that time. Android 9 TV emulator
  installed/launched with cached catalog
  and D-pad navigation; TV action-row code is unchanged, but that AVD still has no outbound data,
  leaving live TV catalog/playback, thumbnail prefetch, Pointer Mode restore, and the
  audio-only/black-screen watchdog pending. Sources Hub header-Refresh forcing has not been
  tapped yet on device (auto-probe and progressive states were verified).

## Product Guardrails

- StreamFlow is a lightweight browser shell for third-party streaming sites and metadata
  catalogs — not a hosting platform or content aggregator.
- Never bypass DRM, authentication, subscriptions, paywalls, or CAPTCHA gates.
- One universal APK with runtime `DeviceFormFactor` detection; TV is primary, phone secondary.
- Main validation device: Hisense A71F (Android 9, API 28, 2 GB RAM, Mali-470). Performance and
  memory discipline matter more than visual effects.
- TV interaction: cursor-free D-pad navigation by default + on-demand Pointer Mode for embeds,
  Cloudflare checks, and custom layouts.
- Playback: website HTML5 player in WebView (`onShowCustomView`) + Media3 ExoPlayer for detected
  direct/HLS/DASH/MP4 streams (hardware decoders first, FFmpeg audio extension fallback,
  external player handoff). libmpv stays removed.

## Architecture Snapshot

- MVVM + manual DI (`AppContainer`); Kotlin Coroutines/Flow; Jetpack Compose (TV Material +
  Material 3); Room; DataStore.
- Source resolution: parallel `SourceResolver` over Stremio addons, 22 active native scrapers
  (NetMirror code retained but disabled) + Torrentio/Debrid fallback, and QuickJS/CloudStream
  plugins, protected by provider health
  tracking and per-provider budgets; Sources Hub runs diagnostic-only direct smoke probes on
  fixed targets without touching playback breaker state.
- Browser: `BrowserEngine`/`WebViewEngine` + spatial D-pad navigation and embed handling.
- Playback: `NativePlaybackController`/`Media3PlaybackController`, `PlayerFallbackPolicy`,
  `SourceHealthProbe`, per-series track preferences, local subtitles.
- UI roots hoist state slices for recomposition isolation; TV and mobile share components and
  theme; baseline profile covers startup/Discover/Details/player hot paths.

## Active Work & Next Steps

1. **Finish on-device verification** on physical Hisense A71F and a network-capable TV image:
   remaining checks are TV Discover Up/Down smoothness with live thumbnails via
   `scripts/perf-check.ps1` / `dumpsys gfxinfo framestats`, audio-only/black-screen watchdog
   fallback, and TV embed Pointer Mode restore. Phone emulator passed compact mobile Details,
   mixed-case/anime/series search, Sources Hub health updates, and One Piece AniKage resolution;
   earlier it also passed hard-error browser fallback.
2. **Validate backup & archive content sources** — AniKage live source resolution is verified on
   the phone emulator (One Piece S1E1, 6 links); VidRock, KickAssAnime, VidLink, NetMirror, and
   Internet Archive on-device playback and the Hisense A71F pass remain pending (NetMirror
   protocol live-verified over plain HTTP 2027-01-01; Archive protocol live-verified, updated
   `5 Fingers` path returned 4 direct links 2027-01-01; playback pending). Re-check VidLink live
   when the network is not blocked by Cloudflare, keep AniKage probes spaced (API is rate-limit
   sensitive; playback depends on the third-party `og.bakayaro.live` proxy), and re-check AniZone
   when `anizone.to` returns. Measure whether staggered provider starts remove CNCVerse HTTP 429
   pile-ups in live multi-provider resolution. Run Sources Hub on emulator/device to verify
   auto-probe caching, progressive `Checking…` rows, forced Refresh, Torrentio
   `Skipped · Debrid not configured`, and Archive `Healthy` on `5 Fingers (1952)`.
   Future providers should follow `docs/SCRAPER_GUIDE.md`.
3. **Next upstream parity ports** (see `docs/streamflow-future-plan.md`): `MegaPlayScraper` is
   now ported in the working tree (unit-tested; live playback still pending). Next: live-triage then
   native port Anikoto (AES-256-CBC / RC4 decryption in Kotlin, bounded per-server probing);
   evaluate Anikage/KickAssAnime parity gaps and remaining orchestration ideas (empty-result second
   pass, priority hold-back) only after measurements.
4. **Tune TV polish** if measurements show prefetch memory pressure or tween still feels slow
   (prefetch depth/row count, Coil cache budget, focus scaling).
5. **Release preparation (Phase 7):** when the user is ready, bump `versionName`/`versionCode`,
   add the matching `## vX.Y.Z` section in `CHANGELOG.md`, run full tests/lint/debug + signed
   release build, and verify upgrade on device.

## Verification Protocol

- Standard checks: `gradlew.bat testDebugUnitTest`, `gradlew.bat lintDebug`,
  `gradlew.bat assembleDebug`; report current `versionName` / `versionCode` when building APKs.
- Focused JVM tests: `PlayerFallbackPolicyTest`, `PlayerTimelineTest`, `NativeScrapersTest`,
  `VidRockScraperTest`, `KickAssAnimeScraperTest`, `VidLinkScraperTest`, `AniKageScraperTest`,
  `AniZoneScraperTest`, `ArchiveOrgScraperTest`, `NetMirrorScraperTest`, `HlsProbeTest`,
  `HubSupportTest`, `ScraperConcurrencyTest`, `Media3MimeTypesTest`, `ScraperHttpAnimeTest`,
  `ScraperHttpReliabilityTest`, `CatalogSearchTest`, `ProviderHealthTrackerTest`,
  `SourceResolverTest`, `AddonJsonParserTest`, `EmbedUrlResolverTest`, `StreamFlowViewModelTest`,
  `DiscoverCatalogLogicTest`.
- Device targets: Hisense A71F (`192.168.1.16:5555`) and local emulator (`emulator-5554`).
  Use `scripts/perf-check.ps1`, `docs/TESTING_STRATEGY.md`, `docs/PERFORMANCE_VALIDATION.md`.
- Manual smoke: Discover Up/Down rows, Details Back focus restore, mobile Details actions,
  browser embed fallback, player tracks/subtitles, sources refresh, settings/backup.

## Known Limitations & Risks

- Auto-fallback only applies to sessions launched from `BrowserScreen`; direct Details playback
  has no web page to fall back to.
- Native playback cannot recover DRM/captcha-protected or audio-only streams; web fallback is
  the safety net.
- Scraper sites change markup/domains often; providers need periodic maintenance and live
  checks even with health tracking/circuit breakers. Sources Hub health reflects the latest
  lookup or direct smoke probe in this app process; diagnostics reset on app restart / Refresh
  Sources while circuit-breaker state is preserved; dead providers are flagged only, not
  auto-disabled. VidLink currently returns Cloudflare 403 from this network and depends on
  `enc-dec.app`; AniKage depends on `og.bakayaro.live` and is rate-limit sensitive; AniZone
  (`anizone.to`) was offline/DNS-unresolvable on 2027-01-01, so its upgraded parser is unit-tested
  against local fixtures but could not be live-validated end-to-end. NetMirror
  depends on the rotating `tv.imgcdn.kim/newtv` host (neighbor mirrors are DNS-blocked/CF-403;
  `checknewtv.php` token discovery is its fallback) and its masters declare many audio/subtitle
  renditions, which is heavy on 2 GB TVs — verify track switching on device. Internet Archive
  covers public-domain `feature_films` movies only (no TV/anime catalog), depends on archive.org
  availability, and item metadata/rights can vary; domain-rotation automation and the remaining
  upstream adaptation backlog (MegaPlay/Anikoto/AnimeWorld/Reanime anime providers,
  QuickJS crypto gaps, remaining orchestration ideas) remain parked in
  `docs/streamflow-future-plan.md` and are not implemented.
- Physical Hisense A71F validation for the latest performance changes is still pending; low-RAM
  Coil cache stays at 32 MB to keep prefetch memory bounded.
- TMDB API keys and release signing come from local/environment configuration, never source.

## Docs Map

- `AGENTS.md` — repo conventions, structure, and detailed historical handoff.
- `docs/SCRAPER_GUIDE.md` — how to add native scrapers, embeds, addons, and plugins.
- `docs/PROJECT_PLAN.md`, `docs/ARCHITECTURE.md`, `docs/DEVELOPMENT_SETUP.md`,
  `docs/TESTING_STRATEGY.md`, `docs/PERFORMANCE_VALIDATION.md`,
  `docs/streamflow-future-plan.md`, `docs/TV_PERFORMANCE_AUDIT_2026-12-29.md`.
- `THIRD_PARTY_NOTICES.md` — upstream GPLv3, cb-providers, and CloudStream attribution.
