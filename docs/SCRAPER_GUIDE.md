# Adding New Scrapers & Sources

This document explains what is needed to expand StreamFlow's content library with new
sources. It covers native scrapers, embed providers, Stremio addons, and QuickJS /
CloudStream plugins.

## Ground Rules

- Plain HTTP + HTML/JSON parsing only. Never bypass DRM, subscriptions, login walls,
  paywalls, or CAPTCHA challenges.
- Prefer public, stable sites with consistent markup or a documented JSON endpoint.
- Every network call must go through the shared HTTP layer (`ScraperHttp`) with a hard
  per-provider time budget and cancellable coroutines.
- Never hardcode credentials, API keys, or private tokens in source code.
- Respect applicable laws and the target site's terms of service.

## Option Comparison

| Option | Best for | Where it lives |
| --- | --- | --- |
| Native scraper | Public streaming sites that expose direct/HLS/MP4 URLs in page HTML or JSON | `integrations/scrapers/` |
| Stremio addon | Existing addon manifests already indexing catalogs/streams | `integrations/addons/` + Sources Hub Addons tab |
| Embed provider | Sites whose player is an iframe page in WebView (no direct stream URL) | `integrations/embeds/EmbedProviderRegistry.kt` |
| QuickJS / CloudStream plugin | Community plugin repositories with their own extractor logic | `integrations/plugins/` + Sources Hub Plugins tab |

Most content-library expansion comes from **native scrapers** and **Stremio addons**.

## Adding a Native Scraper

1. **Pick and verify the target site.**
   - Confirm movie and series URL patterns (TMDB/IMDB/title lookup or search endpoint).
   - Confirm the page exposes playable URLs (`.m3u8`, `.mp4`, `.mpd`, or JSON payload)
     without requiring a browser session, CAPTCHA, or DRM.
   - Note required request headers (Referer, Origin, Cookie, User-Agent) and any
     language/quality labels.

2. **Implement `NativeScraper`** in `integrations/scrapers/` (follow existing files in
   `NativeScrapers.kt` and the provider classes):
   - `id`: stable `"streamflow-<name>"` identifier.
   - `name`: user-facing display name.
   - `description`: short summary shown in Sources Hub.
   - `budgetMs`: hard timeout per scrape (typically 8–15 s; multi-step JSON APIs may use up to 24–25 s). Keep an inner `withTimeoutOrNull(budgetMs - 1_000L)` guard, rethrow `CancellationException`, and when the guard fires call `markScrapeFailure("<Provider> timed out", timeout = true)` so Sources Hub reports `Timed Out` rather than a neutral empty result.
   - `suspend fun getStreams(req: ScrapeRequest): List<ScraperResult>`:
     - `ScrapeRequest` provides `tmdbId`, `mediaType`, `season`, `episode`, `title`,
       `year`, `imdbId`; check `req.isMovie`.
     - Use `ScraperHttp` helpers for GET/POST with timeouts and cancellation.
     - Parse HTML/JSON defensively; return an empty list on no match rather than throwing.
     - Use `parallelUntil(...)` for bounded parallel source/master probing; pass
       `overallTimeoutMs` plus an `enough` threshold on multi-batch probes so an outer timeout
       cannot discard already verified links. Use `parseHlsMaster` + `hlsQualityLabel` for HLS
       masters and `ScraperLanguage.subtitleLanguageCode` for caption language codes. When a
       resolver returns effective request headers (for example a cookie), forward those same
       headers to any follow-up probe and to the returned `ScraperResult.headers`.
     - Return `ScraperResult` entries with the direct playable `url`, plus `quality`,
       `size`, `language`, `name`/`title`, `mimeType`, `type` (`hls`/`mp4`/`dash`/...),
       `headers`, and `subtitles` when available. Set `mimeType` when URLs may be
       extensionless.
     - For HLS masters with `#EXT-X-MEDIA:TYPE=SUBTITLES`, prefer letting Media3 HLS consume
       the native subtitle renditions and count them via `parseHlsMaster().subtitleCount`
       (`ScraperResult.subtitleCount`). Do not also emit sidecar `ScraperSubtitle` entries for
       the same renditions, or the CC dialog will list duplicate tracks. `Media3MimeTypes`
       normalizes common HLS aliases (such as `application/vnd.apple.mpegurl`) to Media3's
       exact `application/x-mpegURL` at the player boundary.

3. **Register the provider** in `NativeScrapers.defaultProviders(http)` in the intended
   priority order. Optionally add its id to:
   - `PRIORITY_IDS` for providers that should always be tried first.
   - `ANIME_ONLY_IDS` for anime-only sources.
   - `LAST_RESORT_IDS` only for torrent/debrid fallback providers.
   If a provider must be temporarily withdrawn (for example NetMirror, whose CDN serves an
   anti-abuse placeholder clip), comment it out of `defaultProviders` with a reason instead of
   deleting the class/tests; update the registry count/order assertions in `NativeScrapersTest`.

   Candidate headers are forwarded automatically by `NativeScrapers.toResolvedCandidate`
   (Referer, Origin, User-Agent, Cookie, plus extra headers) and provider boost, format
   classification, multi-audio detection, and subtitle tracks are derived there.

4. **Curate metadata quality.** Put resolution/language/source info in `ScraperResult`
   consistently so `StreamScoring` ranks sources correctly (4K > 1440p > 1080p > 720p >
   480p, HLS/DASH > MP4, Multi-Audio preferred). Avoid stuffing everything into `title`.
   Honor `ScrapeRequest.bypassCache` when a provider adds short-lived lookup caches so
   Sources Hub probes always exercise the live chain. Plain-HTTP archival catalogs such as
   `ArchiveOrgScraper` are good examples of a login/CAPTCHA/DRM-free provider exposing
   direct media URLs (`advancedsearch.php` + per-item `metadata/{id}`).

5. **Add tests** under `app/src/test/java/com/streamflow/app/integrations/scrapers/`:
   - Unit-test URL building and parsing with fixtures (no live network in unit tests); use
     `testutil/TestHttpServer` when you need real OkHttp/header/redirect behavior on localhost.
   - Verify provider registration and priority order in `NativeScrapersTest`.
   - Add failure-isolation cases (timeouts/empty responses return empty lists cleanly) and cover
     `bypassCache` plus stage failure details for multi-step providers.

6. **Validate on device.**
   - Run `gradlew.bat testDebugUnitTest` and `gradlew.bat lintDebug`.
   - Use the Sources Hub **Scrapers** tab to check the provider appears, can be toggled,
     and returns results for 2–3 representative movie/series titles. Opening Sources Hub
     automatically runs one direct smoke probe pass with progressive `Checking…` rows;
     header **Refresh** forces a re-test.
   - Verify headers/cookies reach Media3 playback (referer-locked streams play) and
     confirm a failed provider does not slow down the whole resolution budget.

7. **Handle failure gracefully.** Scrapers are wrapped with `withTimeoutOrNull(scraper.budgetMs)`,
   so slow/hanging providers fail closed. Health tracking and circuit-breaking are handled
   by `ProviderHealthTracker` / `ScraperHttp` — do not add custom global state. Production
   resolution goes through the shared `ProviderHealthTracker.shared`, and Sources Hub shows a
   per-provider health tag/detail (`Healthy`, `No Results`, `Skipped`, `Timed Out`,
   `HTTP Error`, `Network Error`, `Cooling Down`) from the latest lookup, separate from the
   manual Enable/Disable toggle; dead providers are flagged only, never auto-disabled or hidden.
   Use typed `ProviderOutcome` results (`Skipped("reason")`, `NetworkError(...)` etc.) so the
   health detail is meaningful. Anime-only providers are gated by
   `ScraperHttp.isAnimeTmdbOrNull()` (arm `media` field + bounded TMDB Japanese-animation
   fallback). Some public APIs impose rate limits or depend on third-party proxies; space live
   probes accordingly and avoid retry loops that can trip 429s.
   Record stage-specific reasons with `markScrapeFailure` / `markStageNetworkFailure` and call
   `clearScrapeFailureMarks()` when a retry succeeds so stale detail never leaks into a later
   result. Keep legitimate no-match (`Empty`) neutral (`No Results`), not an error, and only
   mark a fallback domain dead on network/HTTP failure (not when a title simply is not listed).
   `SourceResolver` starts regular providers with a small stagger (`index * 30 ms` in sorted
   priority order, outside each provider's timeout budget, configurable via `providerStaggerMs`)
   to avoid burst rate limits; per-provider budgets are unchanged. When porting an upstream
   plugin, keep local mock tests (`TestHttpServer`) covering lookup/parse/fallback/failure
   paths and keep `THIRD_PARTY_NOTICES.md` current.

## Direct Sources Hub Smoke Probes

`ScraperProbe.kt` / `NativeScrapers.probeScraper()` exercise each provider’s real lookup chain on
fixed targets with bounded concurrency (`ScraperProbeRunner.DEFAULT_CONCURRENCY = 4`) and
`bypassCache = true`:

- Standard movie: `Dune: Part Two (2024)` — TMDB `693134`.
- Anime-only providers: `Jujutsu Kaisen S01E01 (2020)` — TMDB `95479`.
- Internet Archive: `5 Fingers (1952)` — TMDB `59087`.

Probe outcomes use the same `ProviderOutcome` classification as playback and are written only
through `ProviderHealthTracker.recordDiagnostic(...)`. `ScraperHttp.fetch` marks per-request
socket/call timeouts with `lastTimeout` and detail `Request timed out`, so a slow provider shows
`Timed Out` (with latency) instead of `Network Error`; `Network Error` is reserved for DNS,
blocked-host, or connection failures (e.g. `Unable to resolve host`). The Sources Hub scrapers
header explains both labels and notes that probes only record diagnostics: they never disable
providers or alter playback circuit-breaker state. Probes never call breaker/half-open
mutators or `reset`, so testing a provider in Sources Hub cannot poison or reset playback
circuit-breaker state. Torrentio without Debrid returns `Skipped("debrid-not-configured")`
(`Debrid not configured`); with Debrid configured it runs the normal torrent resolution chain.
When adding a provider, verify it appears in `providerInfos()`, receives an appropriate fixed
probe target, and add a `NativeScrapersTest` case for probe classification/failure isolation.

## Adding an Embed Provider

Use this when a site only offers a browser iframe player without a direct stream URL:

1. Add an `EmbedProvider` entry in `integrations/embeds/EmbedProviderRegistry.kt` with its
   id, display name, TMDB-only or IMDB-based URL builder, and any domain checks. List order is
   user-visible: `VidNest` is first so it is the default Web Player in movie/series Sources,
   followed by `VIDsrc` and `SuperEmbed`. Saved websites are no longer part of the movie/series
   Sources drawer; they stay in Library/Websites.
2. Embedded pages open in `BrowserScreen`; native-compatible streams may still be
   auto-launched into the Media3 player and now auto-fallback to the web player on
   failure.
3. Update `EmbedUrlResolverTest` and the Sources Hub copy if the provider list is surfaced
   to users.

## Adding Stremio Addons and Plugins

- **Addons:** users add a Stremio addon manifest URL from **Sources Hub → Addons**. No
  app-code changes are required for standard stream addons.
- **Plugins:** QuickJS or CloudStream plugins can be added through **Sources Hub →
  Plugins** from a repository URL. New plugin runtimes or compatibility shims belong in
  `integrations/plugins/`.

## Information Needed From You

To implement the next scrapers, provide:

1. **2–3 candidate site/addon URLs** (or names) that work without login/DRM/CAPTCHA.
2. **Priority catalogs/languages** (e.g. Hindi, South Indian, anime, English Hollywood/TV,
   regional content).
3. **Preferred route** for each candidate: native scraper, embed provider, Stremio addon,
   or plugin.
4. **Sample titles** (one movie, one series episode) for acceptance checks.

Once those are known, each native scraper is typically one provider class + registration
+ unit tests + device verification.
