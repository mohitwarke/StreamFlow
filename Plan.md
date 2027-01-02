# StreamFlow — Living Plan

_Last updated: 2027-01-02 (v0.17.5 baseline; shipped status condensed; source-expansion plan added)_

This is the concise source of truth for current priorities. Historical release notes and
detailed handoff context live in `AGENTS.md`.

## Current Status

- **Latest release:** `v0.17.5` (`versionCode = 50`) — universal Android TV + smartphone APK,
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
- **Active source-expansion plan:** `docs/SOURCE_EXPANSION_PLAN.md` — Vidy/Movy/Racz first,
  VidRift/CineSrc/VidFast backups; CineJoy/CineLite rejected as native sources. Start with
  Phase 1 Vidy Go/No-Go before editing provider code.
- **Working tree (2027-01-02):**
  - Added `docs/SOURCE_EXPANSION_PLAN.md`, linked from `AGENTS.md` and this plan.
  - **Theme/cache defaults, thumb ratings, in-app YouTube trailer & persistent logo cache:** Mobile now defaults to `AMOLED_BLACK` while TV defaults to `APPLE_TV_CHARCOAL` (`PreferencesDataStore` + `MainActivity` initial theme) and TV defaults `clearCacheOnExit = true`. Discover Hero and poster thumbs show clean `★ X.X` (no `TMDB` prefix); `TMDB X.X` stays inside Content Details and Info dialog. Trailer button opens dedicated in-app `TrailerPlayerDialog` using YouTube's privacy-enhanced official embed (`youtube-nocookie.com/embed/...`) with full WebView cleanup on close and an external `YouTube` fallback button; `parseYoutubeTrailerUrl` now prioritizes `official == true` trailers. `TmdbDetailsArtwork` cache persists across restarts via lightweight `SharedPreferences` (`StreamFlowApp`), `AppleTvHeroBanner` fetches non-active slides in parallel, card taps warm cached logo PNGs immediately, and `OfficialTitleLogo` tightens fade duration (`100 ms`, `0 ms` on cache hit).
  - `THIRD_PARTY_NOTICES.md` exists in the working tree but is currently untracked in git;
    confirm whether it should be committed with the next source/docs change.
  - No source-expansion providers implemented yet.
- **Verification baseline:** see `AGENTS.md` "Current Phase & Handoff"; last recorded detailed
  full JVM pass was 265 tests / 58 suites, `lintDebug` 0 errors / 33 pre-existing warnings, and
  `assembleDebug` with 0 Kotlin warnings. Re-run the standard checks after changes.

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
- Source resolution: parallel `SourceResolver` over Stremio addons, 23 active native scrapers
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

1. **Source expansion (Vidy-first):** complete Phase 1 in `docs/SOURCE_EXPANSION_PLAN.md`
   (movie + TV API capture, HLS master/audio/subtitle/segment/MIME/header checks, dedupe,
   repeat probes, emulator/device), record GO/NO-GO in the probe log, then implement only an
   accepted provider. Fall back to VidRift/CineSrc/VidFast only if Vidy fails; park
   KissKH/Reanime/FlixCloud and other blocked candidates.
2. **Finish on-device verification** on physical Hisense A71F and a network-capable TV image:
   remaining checks are TV Discover Up/Down smoothness with live thumbnails via
   `scripts/perf-check.ps1` / `dumpsys gfxinfo framestats`, audio-only/black-screen watchdog
   fallback, and TV embed Pointer Mode restore. Phone emulator passed compact mobile Details,
   mixed-case/anime/series search, Sources Hub health updates, One Piece AniKage resolution, and
   earlier hard-error browser fallback.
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
