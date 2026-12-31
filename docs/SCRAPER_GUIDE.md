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
   - `budgetMs`: hard timeout per scrape (typically 8–15 s).
   - `suspend fun getStreams(req: ScrapeRequest): List<ScraperResult>`:
     - `ScrapeRequest` provides `tmdbId`, `mediaType`, `season`, `episode`, `title`,
       `year`, `imdbId`; check `req.isMovie`.
     - Use `ScraperHttp` helpers for GET/POST with timeouts and cancellation.
     - Parse HTML/JSON defensively; return an empty list on no match rather than throwing.
     - Return `ScraperResult` entries with the direct playable `url`, plus `quality`,
       `size`, `language`, `name`/`title`, `mimeType`, `type` (`hls`/`mp4`/`dash`/...),
       `headers`, and `subtitles` when available.

3. **Register the provider** in `NativeScrapers.defaultProviders(http)` in the intended
   priority order. Optionally add its id to:
   - `PRIORITY_IDS` for providers that should always be tried first.
   - `ANIME_ONLY_IDS` for anime-only sources.
   - `LAST_RESORT_IDS` only for torrent/debrid fallback providers.

   Candidate headers are forwarded automatically by `NativeScrapers.toResolvedCandidate`
   (Referer, Origin, User-Agent, Cookie, plus extra headers) and provider boost, format
   classification, multi-audio detection, and subtitle tracks are derived there.

4. **Curate metadata quality.** Put resolution/language/source info in `ScraperResult`
   consistently so `StreamScoring` ranks sources correctly (4K > 1440p > 1080p > 720p >
   480p, HLS/DASH > MP4, Multi-Audio preferred). Avoid stuffing everything into `title`.

5. **Add tests** under `app/src/test/java/com/streamflow/app/integrations/scrapers/`:
   - Unit-test URL building and parsing with fixtures (no live network in unit tests).
   - Verify provider registration and priority order in `NativeScrapersTest`.
   - Add failure-isolation cases (timeouts/empty responses return empty lists cleanly).

6. **Validate on device.**
   - Run `gradlew.bat testDebugUnitTest` and `gradlew.bat lintDebug`.
   - Use the Sources Hub **Scrapers** tab to check the provider appears, can be toggled,
     and returns results for 2–3 representative movie/series titles.
   - Verify headers/cookies reach Media3 playback (referer-locked streams play) and
     confirm a failed provider does not slow down the whole resolution budget.

7. **Handle failure gracefully.** Scrapers are wrapped with `withTimeoutOrNull(scraper.budgetMs)`,
   so slow/hanging providers fail closed. Health tracking and circuit-breaking are handled
   by `ProviderHealthTracker` / `ScraperHttp` — do not add custom global state.

## Adding an Embed Provider

Use this when a site only offers a browser iframe player without a direct stream URL:

1. Add an `EmbedProvider` entry in `integrations/embeds/EmbedProviderRegistry.kt` with its
   id, display name, TMDB-only or IMDB-based URL builder, and any domain checks.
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
