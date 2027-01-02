# StreamFlow — Living Plan

_Last updated: 2027-01-02 (v0.17.5 baseline; shipped status condensed; source-expansion plan added)_

This is the concise source of truth for current priorities. Historical release notes and
detailed handoff context live in `AGENTS.md`.

## Current Status

- **Latest release:** `v0.17.6` (`versionCode = 51`) — universal Android TV + smartphone APK,
  `minSdk = 28`, `compileSdk = 36`, JDK 17+.
- **Shipped in `v0.17.5`** (see `AGENTS.md` for the detailed handoff/history):
  - **Sources:** native registry is 24 entries = 23 active native scrapers + Torrentio;
    NetMirror is commented out/disabled (code and tests retained). Added VidRock, KickAssAnime,
    VidLink, AniKage, AniZone, MegaPlay, and Internet Archive; source-provider audit hardening,
    header-safe URL merging + canonical Details resolution identity, merged provider attribution
    (`VidRock + MoveNerds`), VidNest-first web players, Sources Hub health badges + direct smoke
    probes, Media3 MIME normalization, staggered provider launches, 111477 placeholder filtering,
    and timeout diagnostics.
  - **Playback/UI/motion:** Play-button quality badge while loading, compact mobile Details
    action row, browser native→web auto-fallback (`PlayerFallbackPolicy`), larger "You May Also
    Like" posters, mobile Hero parallax, draggable floating bottom tab bar, AMOLED TV sidebar
    polish, loading motion + skeletons, press feedback, high-refresh phone UI, typo-tolerant
    fuzzy search, and TV Discover viewport prefetch/tween.
- **Active source-expansion plan:** `docs/SOURCE_EXPANSION_PLAN.md` — Phase 1 Vidy Go/No-Go is
  **GO native**; `streamflow-vidy` implemented with curated movie/TV lanes + Vidy anime path and
  local `mvm1` decrypt. Phone-emulator gate passed 2027-01-02 (Sources Hub probe `Healthy ·
  13 links · 9.5 s`; Vidy 1080p HLS played real video in Media3; live resolution auto-switched to
  Vidy). Backups (VidRift/CineSrc/VidFast) deferred; CineJoy/CineLite rejected. The 48–72 h
  stability recheck and TV/Hisense pass remain release gates.
- **Working tree (2027-01-02, uncommitted on top of `9626dd4`):**
  - Added `docs/SOURCE_EXPANSION_PLAN.md`, linked from `AGENTS.md` and this plan.
  - **Vidy native provider (`VidyScraper.kt`, `NativeScrapers.kt`, `ScraperModels.kt`, `VidyScraperTest.kt`, `NativeScrapersTest.kt`):** registered `streamflow-vidy` (display name `Vidy`, 24 s budget) right after VidRock → registry is now 25 entries (24 active native + Torrentio). Local `mvm1` FNV/LCG stream-cipher decrypt verified against an independent JS vector; curated lanes (Miami/Chicago/Detroit/Reno/Seattle/Phoenix/Portland/Munich/Berlin/Paris/Mumbai), broken Reno/Seattle subtitle lists excluded, manifest-resolved quality/audio/subtitle counts, explicit `text/vtt` for extensionless subtitles via new `ScraperSubtitle.mimeType`, explicit `video/mp4` for Berlin direct MP4, and Vidy's Anikoto anime path in the same provider. Desktop-JVM probe: anime path returned 10 HLS sources (1080p SUB/DUB + 10 VTT); `/seed` and `/{lane}/sources` still return Cloudflare HTTP 403 to desktop OkHttp/curl (Node passes) and one early emulator probe hit a transient `seed HTTP 403`, but the phone-emulator gate passed on the final build: Sources Hub probe **Healthy · 13 links · 9.5 s**, Details Sources showed Vidy 1080p HLS/MP4 lanes (with `CC (1)`), and Vidy playback rendered real video frames in Media3 (no TLS/WAF evasion attempted). Temporary `VidyLiveProbeTest.kt` removed after probing; `THIRD_PARTY_NOTICES.md` is staged for the next commit.
  - **Artwork/logo polish, Hero tap & single-reveal Details hero (`TmdbCatalogClient.kt`, `NativeCatalogRepository.kt`, `OfficialTitleLogo.kt`, `DiscoverComponents.kt`, `NativeDiscoverScreen.kt`, `NativeContentDetailsScreen.kt`, `MobileAppRoot.kt`, `TvAppRoot.kt`, `TrailerPlayerDialog.kt`):** Metahub logo fallback when TMDB has no usable PNG logo; cached artwork without a logo is enriched; `OfficialTitleLogo` falls back across candidates and drops hidden fallback text once loaded; phones get whole-hero tap-to-Details (not `clickable` on TV so no stray D-pad focus stop); Details shows a dark skeleton instead of the old text-baked poster while an uncached online first open awaits clean textless art + logo (instant when cached/prefetched/Hero/revisited, card fallback offline); Discover pre-warms first 6 non-Hero titles (2-way, disk-only hero, `150 ms` delay) plus 220 ms TV focus-dwell prefetch; `TrailerPlayerDialog` loads a local YouTube embed HTML shell via `loadDataWithBaseURL("https://www.youtube.com/", ...)` with strict-origin referrer (fixes YouTube Error 153).
  - **Mobile bottom bar smoothness (`JellyTabBarMotion.kt`, `MobileAppRoot.kt`):** removed tab-icon popup/track lift springs (pill-only glide + squash/stretch), added double-squash guard in `selectTab`, hoisted bar/pill styling, `jelly.frame` read only inside `graphicsLayer`, and one-frame deferred tab navigation (`withFrameNanos`) so the pill starts moving before the destination screen composes.
  - **v0.17.6 hotfix pass (2027-01-03):** swapped mobile player vertical gestures to **Volume on LEFT / Brightness on RIGHT** with top/bottom 10% edge guards, real system brightness read on drag start, and thumb-opposite gauge alignment (`PlayerTimeline.kt`, `NativeVideoPlayerScreen.kt`); fixed stuck mobile top status/notification bar & bottom nav bar by tracking both `statusBars` and `navigationBars` insets, re-hiding on orientation changes & window refocus, retrying after OEM gesture settling, and hiding on control auto-hide; replaced the cramped `22 dp` `Slider` with a smooth `Canvas`-based `PlayerScrubBar` (`44 dp` mobile touch target, local drag fraction, zero parent recomposition lag); fixed Details freeze/scroll lock across stacked **You May Also Like** navigation by keying per-title `LazyListState`, inner `key(content.id)` Details subtree, and season-keyed episode row (`NativeContentDetailsScreen.kt`, `DetailsComponents.kt`), making `HeroStretchState` drag updates synchronous and releasing stretch on downward fling (`HeroParallax.kt`), capping saved/related caches at 16 entries, and debouncing artwork cache JSON persistence off the main thread (`TmdbCatalogClient.kt`, `StreamFlowApp.kt`, `debounceMs = 1_500L` in prod / `0L` default for tests); fixed cross-source subtitle loading by forwarding `sub.headers` on `DetectedSubtitleTrack` (`BrowserState.kt`, `NativeScrapers.kt`) into 3-tier `HostScopedSubtitleHttpDataSourceFactory` routing (`Media3PlayerFactory.kt`), treating `und`/`unk` as null so label fallback runs, handling multi-word labels (`English SDH`/`CC`/`Forced`) in `ScraperLanguage.kt`, prioritizing full tracks before SDH/Forced, fixing MovieBox's `"ScraperSubtitle"` literal fallback + missing `lan` key + caption header scoping (`MovieBoxScraper.kt`), and adding readable labels + MIME inference in `CncVerseScraper.kt`. Tests: **299 across 63 suites, 0 failures** (`PlayerTimelineTest`, `SubtitleMimeTypeTest`); `lintDebug`: 0 errors / 33 pre-existing warnings (+ 1 hint); `assembleDebug`: 0 Kotlin warnings (`versionName = "0.17.6"`, `versionCode = 51`).
  - **Dynamic player nav-bar tracking & manual Sources Ping All (2027-01-02):** switched mobile `NativeVideoPlayerScreen` from static `navigationBarsIgnoringVisibility` to visibility-aware `WindowInsets.navigationBars.union(WindowInsets.displayCutout)` with `BEHAVIOR_DEFAULT` (and 2.8 s auto-rehide when controls are hidden) so bottom controls slide smoothly UP when the user reveals the nav bar and BACK DOWN when it hides; removed automatic 24-provider probing on Sources Hub open (`LaunchedEffect(scraperProviders)`) and `refreshSources()`, adding an explicit on-demand **Ping All** button in the Native Cloud Scrapers header to prevent unnecessary rate limits / HTTP 429s before playback.
  - **Punkflix broken HLS subtitle filtering & mobile player nav-bar clearance (2027-01-02):** filtered out Punkflix's broken `application/x-mpegURL` (`subs:*`) duplicate subtitle tracks in `Media3PlaybackController.rebuildTracks` whenever working `stream.subtitleTracks` JSON VTTs are present (and cleared stale saved manifest labels so auto-selection immediately moves to the working sidecar `English` track); lifted mobile player bottom controls and `Unlock Controls` using `WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.safeDrawing)` with `animateDpAsState` so swiping up the transient 3-button/gesture nav bar never covers `CC` / `Server` / `1.0x`. Live emulator verification on *Avengers: Infinity War* (`emulator-5554`) confirmed **`CC: English (3)` auto-selected on launch**, rendered live dialogue cues (`"as your minds collapsed into madness."`, `"Mmm, a little bit, yeah."`, `"to try to stop Thanos."`) with **zero `404` / track errors** in logcat, showed the vertical **Volume gauge (`45%` → `68%`)** on swipe, and kept `1.0x` / `Server` cleanly above the visible `◄ ● ■` nav bar. Live provider check confirmed `cncverse.dpdns.org/u/p_s3ten9issqw457/...` returns `HTTP 200 OK` (10.3 KB, 11 streams) and `vegamoviez.im/search.php?q=tt4154756` returns `HTTP 200 OK`.
  - **Default subtitles, mobile swipe gestures & flipping Play badge (2027-01-02):** changed default `preferredSubtitleLanguage` from `OFF` to `ENGLISH` in `BrowserPreferences.kt` and `PreferencesDataStore.kt` (updated `StreamFlowViewModelTest`); upgraded mobile `NativeVideoPlayerScreen` vertical brightness/volume swipe gestures with real system-brightness initialization, `roundToInt()` volume stepping, `change.consume()`, non-clickable `PlayerView`, a dedicated `VerticalGestureOverlayState` + side vertical gauge pill (never covered by the user's thumb, zero full-player recomposition per drag frame), fixed stale `optionPills` closures, and skipped redundant `CaptionStyleCompat` updates in `Media3PlaybackController.updateView`; added `cycleBadgeWithStatus` on `UniversalActionButton` (enabled on mobile Details `Play`) to flip smoothly between `1080p` and `Multi-Audio` every 2.6 s instead of clipping (TV keeps both side by side).
  - **Subtitle defaults, OpenSubtitles sync ranking & live delay offset (2027-01-02):** fixed `MovieBoxScraper` putting label text into `lang` instead of ISO codes; normalized `Media3PlayerFactory.buildMediaItem` subtitle languages to ISO-639 and set `C.SELECTION_FLAG_DEFAULT` for the configured preferred language; fixed `localConfigs` MIME inference to inspect `sub.uri` instead of `sub.label`; hardened `HostScopedSubtitleHttpDataSourceFactory` URL normalization and known external subtitle host matching; separated `pendingExactSubtitleLabel` in `Media3PlaybackController` so loading OpenSubtitles never prematurely matches an existing built-in `"English"` track; added a preferred-language fallback matcher for non-ISO track labels; wrapped Media3 `TextRenderer` in `SubtitleOffsetRenderer` (`ForwardingRenderer`) for live zero-rebuffer `-0.5s` / `+0.5s` / `Reset` subtitle sync controls inside the player CC dialog (plus a clear hint when default subtitles are `Off` in Settings); upgraded `OpenSubtitlesClient` to parse `fpsMilli`, `releaseFormat`, `releaseGroup`, and split `CD1`/`CD2` flags, rank standard 23.976/24 fps full releases and active stream release matches above split/DVD/47.95 fps entries, and display FPS/format details in `OnlineSubtitlePickerDialog` with TV focus rings.
  - **Trailer launch & full-repo audit/hardening (2027-01-02):** replaced in-app WebView `TrailerPlayerDialog.kt` with direct native YouTube app launching via [TrailerLauncher.kt](file:///d:/repo/StreamFlow/app/src/main/java/com/streamflow/app/ui/discover/TrailerLauncher.kt) (`vnd.youtube:<id>` first, falling back to HTTPS YouTube/SmartTube/browser; removed `activeTrailerRequest` from `MobileAppRoot`/`TvAppRoot`; fixed `TmdbCatalogClient.fetchYoutubeTrailerUrl` for `ContentType.EPISODE`; added `TrailerLauncherTest.kt`). Following a file-by-file audit across all 166 Kotlin files:
    - **UI/TV/mobile bugs & smoothness:** fixed stale-episode auto-play race on season/episode switch (`NativeContentDetailsScreen.kt`), bottom `navigationBarsPadding()` when no related items exist, and split sticky-header collapse alpha into `graphicsLayer` (stops per-frame Details recomposition); fixed inline `SourcesDrawerDialog` double-Back race, removed unused params/icons, keyed live candidates by `id`, fixed `ContentInfoDialog` duplicate `LazyRow` keys & stray TV backdrop focus stop (`DetailsComponents.kt`); fixed unreachable TV `ContinueWatchingCard` remove button (`hasFocus`) and unattached `firstItemFocusRequester` (`DiscoverComponents.kt`); fixed TV sidebar Back `KeyUp` bleed, paused collapsed sidebar clock polling, and moved sliding highlight offset into `graphicsLayer` (`TvAppRoot.kt`); fixed non-consuming overlay `pointerInput(Unit) {}` touch bleed-through on both roots, duplicate imports/`pendingNavJob` recomposition (`MobileAppRoot.kt`); converted `StreamFlowType` color-bearing styles to dynamic getters (`StreamFlowTypography.kt`); moved `pressScale` (`TvFocus.kt`) and `OfficialTitleLogo` fade to `Animatable` in `graphicsLayer`; cancelled `settleJob` in `HeroStretchState.snapTo` (`HeroParallax.kt`); keyed `AppUpdateDialog` focus on `downloadState::class`; guarded `SearchScreen` `isImeVisible` to TV only; fixed `NativeDiscoverScreen` grid `(0,0)` focus registration and stale `recordFocus` closure; fixed `SourcesUrlDialog` URL normalization and hidden ignored Name field for Plugin Repos; remembered `WebsiteAvatarBadge` `ImageRequest`.
    - **Playback/core/browser:** tracked `activeStreamUrl` instead of `activeCandidateIndex` during live re-sorting + restored `screenBrightness` + cleared `controller` on dispose (`NativeVideoPlayerScreen.kt`); kept `pendingSavedAudioLabel` pending until tracks arrive, cleared stale errors on `addExternalSubtitle`, and handled `STATE_ENDED` replay (`Media3PlaybackController.kt`); guarded 2-label public suffixes in `SubtitleMimeType.isSameOriginFamily`; fixed `parseNativeProgressKey` lowercase IDs (`PlaybackSession.kt`), `SourceResolver.mergeCandidates` `subtitleCount`, `WebViewEngine` `JSONTokener` unescaping + `JSONObject.quote`, `NativeCatalogRepository` `ensureActive()`, migration-free `tmdb-<type>-<id>` / `imdbId` parsing in `WatchlistEntity.toStreamContent()`, `AppUpdateInstaller` relative HTTPS redirects, `BackupCodec` UTF-8 byte-size check, `exportBackupJson()` on `Dispatchers.IO`, and `resolveQueuePlayback` cache eviction only after full queue failure.
    - **Integrations/scrapers:** prevented Trakt from scrobbling `SERIES` as `"movie"`, reused `ScraperHttp.shared`, rethrew `CancellationException`, and added refresh `Mutex` (`TraktClient.kt`, `TraktManager.kt`); fixed `CncVerse` `behaviorHints.proxyHeaders.request` & empty headers; fixed `NativeScrapers.sharedRequest()` cancellation poisoning; fixed `DebridResolver` Torbox validation (`optBoolean("success", false)`) and `DebridFileSelection` dotless filename check; fixed `AddonJsonParser` case-insensitive prefix/suffix stripping; wrapped `CloudStreamPluginRuntime` `DexFile` in `try/finally`; bounded `MovieBox` `resultCache` (`BoundedTtlCache`), respected `bypassCache`, deduped shared captions, and fixed `CloudFront-Policy` `star < 0`; fixed `HubResolver.fastdl` regex, `Hdhub4u` relative permalinks, `VidRock` `Range: bytes=0-127` MP4 probing & `error` truthiness, `VidLink` HTTP `429` handling, `PurStream` `pick.str("id")`, `Hindmoviez` `URLDecoder` safety, `M3uPlaylistParser` query-string check, `Vidy` extensionless VTT MIME / `Movie` filter / `3rd season` marker; added `overallTimeoutMs` on `MoveNerds`, `KickAssAnime`, `AniKage`; bounded `OpenSubtitlesClient` body reads to 2 MB; switched `TmdbCatalogClient` artwork cache eviction from `clear()` to LRU removal; rethrew `CancellationException` in `CatalogProviderRegistry`, `AniZoneScraper`, `MegaPlayScraper`.
  - **Mobile Sources drawer, Details action row & theme-matched system bars (`DetailsComponents.kt`, `NativeContentDetailsScreen.kt`, `UniversalControls.kt`, `MainActivity.kt`, `themes.xml`):** moved `SourcesDrawerDialog` from a separate Android `Dialog` window (whose `navigationBars` insets can report `0 px` on MIUI/HyperOS and other OEM skins) to an inline full-screen overlay inside `MainActivity`'s real window with `BackHandler`, a tap-consuming drawer surface, hoisted panel/row/badge shapes and colors, `remember(candidate)` metadata formatting, and `AppleTvEaseOut` slide/fade. Framed cleanly between `.statusBarsPadding()` and `.navigationBarsPadding()` BEFORE `.clip/.background/.border` (symmetric `28 dp` rounded corners ending above the 3-button/gesture nav bar) with `SourcesLazyList` (`LazyColumn`, `20 dp` bottom padding) and a wrapping `FlowRow` for `Web Players` (`VidNest`, `VIDsrc`, `SuperEmbed`). Updated mobile Details row 1 to full-width `Play` (`weight(1f)`, `46 dp`) beside the three `40 dp` icon circles (`Watchlist`, `Trailer`, `Info`) with centered `UniversalActionButton` content, keeping `Sources (N)` in place on row 2 (TV layout unchanged). Matched Android status bar and 3-button/gesture navigation bar to the active StreamFlow theme (`AMOLED`, `Charcoal`, `Deep Slate`, `Warm Obsidian`), set transparent bar defaults in `themes.xml`, and disabled Android 10+ forced navigation-bar contrast scrim.
  - **Expanded Discover OTT shelves & balanced curation (`TmdbCatalogClient.kt`, `DiscoverCatalogLogic.kt`):** relaxed `passesTmdbCuration` `HOME` non-English floor (`180/6.5` → `50/5.8`) and English floor (`60/5.6` → `30/5.4`, TV `40/6.0` → `25/5.8`) so recent anime, K-dramas, Bollywood, and international releases are no longer stripped out. Added dedicated OTT & global streaming shelves (`On Netflix`, `On Prime Video`, `On Apple TV+`, `On Disney+`, `On Max`, `On Hulu`, `On Crunchyroll`, `Anime Series`, `Korean Dramas`, `Bollywood & Hindi`), ordered them cleanly in `DiscoverShelfOrder`, and scoped `curateDiscoverHomeShelves` so OTT platform shelves deduplicate only within themselves (keeping flagship hits visible on their platform rows).
  - **Online + manual subtitles (`OpenSubtitlesClient.kt`, `StreamFlowViewModel.kt`, `NativeVideoPlayerScreen.kt`, `Media3PlaybackController.kt`, `Media3PlayerFactory.kt`, `NativePlaybackController.kt`, `OpenSubtitlesClientTest.kt`):** zero-key OpenSubtitles v3 Stremio addon search reachable from CC via **Load from OpenSubtitles…** (`OnlineSubtitlePickerDialog` with loading/error/retry and language filter chips), alongside **Load Subtitle File…** for local files. Added dynamic cross-origin subtitle header isolation (`dynamicCrossOriginSubtitleUrls`) and fixed multi-wave `pendingSavedSubtitleLabel` selection loss; subtitles carry real language/MIME. Phone-emulator check (2027-01-02) confirmed the CC dialog lists both actions and loading from OpenSubtitles attached `English · Dune_ Part Three (2026) (1080P) V2` to the playing Vidy session.
  - **Emulator verification (Android 14 phone, `emulator-5554`, final debug build):** Discover loaded with clean Hero and Continue Watching progress saved after playback; Dune: Part Three Details revealed the clean textless backdrop + official logo with no old-poster flash and showed `Play 1080p`; Sources drawer merged `VidRock + Vidy`, listed multiple Vidy 1080p HLS/MP4 sources (some with `CC (1)`), plus MoveNerds and CNCVerse; selecting a Vidy source played real video frames; while playing VidRock, live source resolution auto-switched to Vidy 1080p (`Better source found`); Sources Hub auto-probe reported `Vidy · Healthy · 13 links · 9.5s` (overview `4/24 healthy` on the slow emulator link); bottom tab switching worked without crashes. OpenSubtitles picker/search/attach verified (see subtitles bullet). Not yet re-checked on emulator this pass: trailer embed dialog, local file picker result, TV/Hisense checks, forced Sources Hub header Refresh tap.
- **Verification baseline:** full `testDebugUnitTest` passes **283 tests / 61 suites, 0 failures**; `lintDebug` reports **0 errors / 33 pre-existing warnings (+ 1 hint)**; `assembleDebug` succeeds with 0 Kotlin warnings (`versionName = "0.17.5"`, `versionCode = 50`). See `AGENTS.md` "Current Phase & Handoff".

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
- Source resolution: parallel `SourceResolver` over Stremio addons, 24 active native scrapers
  (NetMirror code retained but disabled) + Torrentio/Debrid fallback, and QuickJS/CloudStream
  plugins, protected by provider health tracking and per-provider budgets; Sources Hub runs
  diagnostic-only direct smoke probes on fixed targets without touching playback breaker state.
- Web players/embeds (`EmbedProviderRegistry`): VidNest, VIDsrc, SuperEmbed.
- Browser: `BrowserEngine`/`WebViewEngine` + spatial D-pad navigation and embed handling.
- Playback: `NativePlaybackController`/`Media3PlaybackController`, `PlayerFallbackPolicy`,
  `SourceHealthProbe`, per-series track preferences, local subtitles.
- UI roots hoist state slices for recomposition isolation; TV and mobile share components and
  theme; baseline profile covers startup/Discover/Details/player hot paths.

## Active Work & Next Steps

> New source work must follow `docs/SOURCE_EXPANSION_PLAN.md`: validate Vidy/Movy/Racz first
> (Go/No-Go), then VidRift/CineSrc/VidFast only after playback + Android WebView/device +
> dedupe checks. Do not add CineJoy/CineLite as native sources or add a new player engine.

1. **Vidy stability recheck (release gate):** phone-emulator Sources Hub probe (`Healthy · 13
   links · 9.5 s`) and Vidy 1080p HLS playback passed on 2027-01-02 (one earlier probe hit a
   transient `seed HTTP 403`; desktop JVM still gets 403). No TLS/WAF evasion. Complete the
   48–72 h stability recheck and TV/Hisense pass before release; if the 403 becomes persistent on
   Android, mark movie/TV lanes NO-GO from this network and decide between anime-only Vidy or
   Phase 2 backups (VidRift/CineSrc/VidFast). Park KissKH/Reanime/FlixCloud and other blocked
   candidates.
2. **Finish on-device verification** on physical Hisense A71F and a network-capable TV image:
   remaining checks are TV Discover Up/Down smoothness with live thumbnails via
   `scripts/perf-check.ps1` / `dumpsys gfxinfo framestats`, audio-only/black-screen watchdog
   fallback, and TV embed Pointer Mode restore. Phone emulator passed compact mobile Details,
   mixed-case/anime/series search, Sources Hub health updates, One Piece AniKage resolution,
   OpenSubtitles attach in the player, Vidy resolve + playback, and earlier hard-error browser
   fallback.
3. **Validate backup & archive content sources** — AniKage live source resolution is verified on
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
4. **Next upstream parity ports** (see `docs/streamflow-future-plan.md`): `MegaPlayScraper` is
   ported and shipped in `v0.17.5` (live playback still pending). Next: live-triage then native
   port Anikoto (AES-256-CBC / RC4 decryption in Kotlin, bounded per-server probing). Reanime is
   parked pending the Cloudflare Turnstile/FlixCloud access issue; evaluate
   Anikage/KickAssAnime parity gaps and remaining orchestration ideas (empty-result second pass,
   priority hold-back) only after measurements.
5. **Tune TV polish** if measurements show prefetch memory pressure or tween still feels slow
   (prefetch depth/row count, Coil cache budget, focus scaling).
6. **Release preparation (Phase 7):** when the user is ready, bump `versionName`/`versionCode`,
   add the matching `## vX.Y.Z` section in `CHANGELOG.md`, run full tests/lint/debug + signed
   release build, and verify upgrade on device.

## Verification Protocol

- Standard checks: `gradlew.bat testDebugUnitTest`, `gradlew.bat lintDebug`,
  `gradlew.bat assembleDebug`; report current `versionName` / `versionCode` when building APKs.
- Focused JVM tests: `PlayerFallbackPolicyTest`, `PlayerTimelineTest`, `NativeScrapersTest`,
  `VidyScraperTest`, `OpenSubtitlesClientTest`,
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
  upstream adaptation backlog (Anikoto/AnimeWorld/Reanime anime providers; Reanime/FlixCloud
  parked pending access; QuickJS crypto gaps, remaining orchestration ideas) remain parked in
  `docs/streamflow-future-plan.md` and are not implemented.
- Vidy's `/seed` and `/{lane}/sources` return Cloudflare HTTP 403 to desktop OkHttp/curl from this
  network (Node passes) and returned a transient `seed HTTP 403` on one early phone-emulator probe;
  later emulator probes and playback passed without evasion. Android stability is still being
  watched and a 48–72 h recheck is required before treating movie/TV lanes as stable. No
  TLS-fingerprint or WAF circumvention is attempted.
- Physical Hisense A71F validation for the latest performance changes is still pending; low-RAM
  Coil cache stays at 32 MB to keep prefetch memory bounded.
- TMDB API keys and release signing come from local/environment configuration, never source.

## Docs Map

- `AGENTS.md` — repo conventions, structure, and detailed historical handoff.
- `docs/SCRAPER_GUIDE.md` — how to add native scrapers, embeds, addons, and plugins.
- `docs/SOURCE_EXPANSION_PLAN.md` — live verification evidence, rejected candidates, and the
  Vidy-first source expansion handoff plan.
- `docs/PROJECT_PLAN.md`, `docs/ARCHITECTURE.md`, `docs/DEVELOPMENT_SETUP.md`,
  `docs/TESTING_STRATEGY.md`, `docs/PERFORMANCE_VALIDATION.md`,
  `docs/streamflow-future-plan.md`, `docs/TV_PERFORMANCE_AUDIT_2026-12-29.md`.
- `THIRD_PARTY_NOTICES.md` — upstream GPLv3, cb-providers, and CloudStream attribution.
