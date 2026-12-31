# StreamFlow — Living Plan

_Last updated: 2026-12-31 (post-v0.17.4 working tree)_

This is the concise source of truth for current priorities. Historical release notes and
detailed handoff context live in `AGENTS.md`.

## Current Status

- **Latest release:** `v0.17.4` (`versionCode = 49`) — universal Android TV + smartphone APK,
  `minSdk = 28`, `compileSdk = 36`, JDK 17+.
- **Unreleased working tree:**
  - Mobile Details action buttons reverted to `v0.17.4` (`44 dp` full-size buttons, full `Play` /
    `Play S1E1` + quality/`Multi-Audio` label, `expandable` Watchlist/Trailer/Info with highlight)
    and wrapped in `FlowRow` so narrow 360 dp phones never clip secondary buttons off-screen.
    TV action row is unchanged.
  - Browser-launched native playback (websites + embeds) now auto-falls back to the web player
    on hard errors (after backup-candidate failover), unsupported streams, and audio-only /
    black-screen playback (`PlayerFallbackPolicy`); TV embed fallback restores Pointer Mode.
    Direct Details playback keeps its error dialog because no web page is behind it.
  - TV Discover thumbnail scrolling: viewport-aware bidirectional Coil prefetch (visible rows ±1,
    first 8 posters) plus a fixed `190 ms` bring-into-view tween replacing the default spring.
  - Cleanup: removed unused `AddonJsonParser.computeScore`.
  - Docs: added `docs/SCRAPER_GUIDE.md`, rewrote this concise living plan, updated `AGENTS.md`.
- **Verification (JVM/build):** `testDebugUnitTest` passes 166 tests / 41 suites;
  `lintDebug` reports 0 errors / 33 pre-existing warnings; `assembleDebug` succeeds with
  0 Kotlin warnings (`versionName = 0.17.4`, `versionCode = 49`).
- **Verification (emulator, 2026-12-31):** Android 14 phone emulator (360 dp width) passed:
  mobile Details action bar renders the TV-style single row for movies and series (including
  `Sources (27)`; Play, Sources, Watchlist, Trailer, Info all fully visible), Sources drawer
  opens, and a local HTTPS test page with a 404 `.mp4` confirmed auto-handoff to native
  ExoPlayer then auto-return to the web player with the fallback notice after ~1 s. Android 9 TV
  emulator: installs/launches and navigates, and direct Details playback still shows its error
  dialog; TMDB catalog and stream playback were unavailable because that AVD had no working
  outbound data, leaving TV thumbnail prefetch, TV Pointer Mode restore, and the
  audio-only/black-screen watchdog unverified on device.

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
- Source resolution: parallel `SourceResolver` over Stremio addons, 17 native scrapers +
  Torrentio/Debrid fallback, and QuickJS/CloudStream plugins, protected by provider health
  tracking and per-provider budgets.
- Browser: `BrowserEngine`/`WebViewEngine` + spatial D-pad navigation and embed handling.
- Playback: `NativePlaybackController`/`Media3PlaybackController`, `PlayerFallbackPolicy`,
  `SourceHealthProbe`, per-series track preferences, local subtitles.
- UI roots hoist state slices for recomposition isolation; TV and mobile share components and
  theme; baseline profile covers startup/Discover/Details/player hot paths.

## Active Work & Next Steps

1. **Finish on-device verification** on physical Hisense A71F and a network-capable TV image:
   remaining checks are TV Discover Up/Down smoothness with live thumbnails via
   `scripts/perf-check.ps1` / `dumpsys gfxinfo framestats`, audio-only/black-screen watchdog
   fallback, and TV embed Pointer Mode restore. Phone emulator already passed mobile Details
   actions and hard-error browser fallback.
2. **Expand content sources** — needs user input: 2–3 candidate sites/addons, priority
   languages/catalogs, and preferred route (native scraper / embed / addon / plugin). Follow
   `docs/SCRAPER_GUIDE.md`; each native scraper = provider class + registration + tests.
3. **Tune TV polish** if measurements show prefetch memory pressure or tween still feels slow
   (prefetch depth/row count, Coil cache budget, focus scaling).
4. **Release preparation (Phase 7):** when the user is ready, bump `versionName`/`versionCode`,
   add the matching `## vX.Y.Z` section in `CHANGELOG.md`, run full tests/lint/debug + signed
   release build, and verify upgrade on device.

## Verification Protocol

- Standard checks: `gradlew.bat testDebugUnitTest`, `gradlew.bat lintDebug`,
  `gradlew.bat assembleDebug`; report current `versionName` / `versionCode` when building APKs.
- Focused JVM tests: `PlayerFallbackPolicyTest`, `PlayerTimelineTest`, `NativeScrapersTest`,
  `ScraperHttpReliabilityTest`, `AddonJsonParserTest`, `EmbedUrlResolverTest`,
  `StreamFlowViewModelTest`, `DiscoverCatalogLogicTest`.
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
  checks even with health tracking/circuit breakers.
- Physical Hisense A71F validation for the latest performance changes is still pending; low-RAM
  Coil cache stays at 32 MB to keep prefetch memory bounded.
- TMDB API keys and release signing come from local/environment configuration, never source.

## Docs Map

- `AGENTS.md` — repo conventions, structure, and detailed historical handoff.
- `docs/SCRAPER_GUIDE.md` — how to add native scrapers, embeds, addons, and plugins.
- `docs/PROJECT_PLAN.md`, `docs/ARCHITECTURE.md`, `docs/DEVELOPMENT_SETUP.md`,
  `docs/TESTING_STRATEGY.md`, `docs/PERFORMANCE_VALIDATION.md`,
  `docs/TV_PERFORMANCE_AUDIT_2026-12-29.md`.
