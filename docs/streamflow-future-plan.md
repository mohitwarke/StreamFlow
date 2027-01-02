# StreamFlow — Parked Future Plan

_Last updated: 2027-01-02 (MegaPlay landed in v0.17.5; Reanime parked pending Turnstile/FlixCloud access)_

This file holds parked/deferred items kept out of the active plan; landed work is summarized in
section 3 and pruned from the backlog.

## 1. Automated domain-rotation handling (deferred / keep aside)

**Goal:** Detect when a scraper's site moves to a new domain and update the source without waiting for a full APK release.

**Current state (already adapted from upstream):**
- `HubSupport.kt` already has the upstream `SiteDomains` pattern: reads community
  `https://raw.githubusercontent.com/SaurabhKaperwan/Utils/refs/heads/main/urls.json`,
  caches 6 h, retries a failed load after 60 s, and blacklists dead hosts for 5 min.
- Providers using it today: AnimeSalt, 4KHDHub, Hdhub4u, Hindmoviez, MoviesDrive, NetMirror
  (currently disabled in the default registry), Torrentio, VegaMovies (plus HubCloud-family
  `HubResolver` callers).
- Still hardcoded per scraper: CNCVerse, HdHub, VidRock, MovieBox, PurStream, 111477, MoveNerds,
  4Movies, LMScript, DesiFlix, VidLink, KickAssAnime, AniZone, AniKage (archive.org is stable
  and does not need rotation).

**Two-layer design (parked; do not implement yet):**
1. **Runtime domain manifest**
   - Centralize all scraper bases/API/media bases and derived `Referer`/`Origin` headers.
   - Replace the raw community JSON with a StreamFlow-owned manifest over HTTPS with last-known-good
     local cache and validation (HTTPS only, allowlisted provider IDs, reject private/local hosts,
     signature/checksum). Use the community list only as an unverified candidate hint.
   - Probe candidates before adopting; keep the old domain if none pass.
   - Covers domain-only moves without an APK update; protocol/API/key changes still require code.
2. **Scheduled `domain-health` GitHub Actions workflow**
   - Runs on schedule + `workflow_dispatch`; smoke-tests each provider with fixed titles.
   - Classifies DNS/HTTP/blocked/parked/no-playable-link failures.
   - Collects candidates only from trusted sources (redirects, canonical/OG links, maintained
     candidate list, community list).
   - Requires provider-specific contract validation (expected JSON/HTML shape + a playable link),
     not just HTTP 200.
   - Domain-only validated updates: update manifest, run tests/lint/build, open PR; protocol
     changes open an issue/PR with diagnostics instead of auto-editing scraper logic.
   - Guardrails: no auto-merge for code; optional auto-merge only for signed manifest changes;
     GitHub runner blocks (Cloudflare/geo) alert rather than delete config; never bypass access
     restrictions.

## 2. Adapt from upstream — prioritized backlog

**Source inspected:** external upstream GPLv3 TV reference (separate KMP mobile project is out of
scope). StreamFlow's native scraper layer was originally adapted from this upstream, and the
`HubSupport.kt` / `SiteDomains` / `ScraperHttp` equivalents are already present. Only remaining
gaps are listed below.

**Licensing:** any ported upstream code/plugins stay GPLv3; keep the upstream reference and keep
third-party attribution current (`THIRD_PARTY_NOTICES.md` now covers upstream GPLv3 references,
cb-providers, and CloudStream compatibility).

### 2.1 Anime providers from upstream plugins — triage, then native port (high priority)

The upstream plugin manifest (v1.1.4) lists sources not in StreamFlow's native
registry. Plan: live-test each chain on fixed anime targets, keep only working ones, and port them
as native `NativeScraper`s (preferred: circuit breaker/probes/Sources Hub health, no JS memory cost
on 2 GB TVs) with local mock tests.

- **MegaPlay** (`megaplay.buzz`) — **ported in `v0.17.5`** (`MegaPlayScraper.kt`,
  `MegaPlayScraperTest.kt`; live playback still pending): TMDB → ARM → MAL/AniList id →
  `/stream/{mal|ani}/{id}/{ep}/{sub|dub}` → `"File N"` title →
  `/stream/getSources?id=N&platform=OTHER` → AES-256-CBC decrypt of base64url `enc` (plugin
  key/IV scheme; zero-padded 16-char key to 32 bytes; accept both IV variants) → HLS master +
  subtitle tracks; `enc-dec.app/api/dec-megaplay` only as fallback. Needs
  `Origin`/`Referer`/`X-Requested-With: XMLHttpRequest` on API calls and `Origin`/`Referer` on
  playback. Local decrypt is required because `enc-dec.app` can be Cloudflare-blocked.
- **Anikoto** (`anikototv.bz`, `anikototv.to`): ARM → AniList/Kitsu titles → `/filter?keyword=…&page=1`
  → normalized-title match → `/watch/<slug>/ep-N` → `/ajax/episode/list/{id}?vrf=` (base64 of
  RC4("simple-hash", id)) → `data-ids` → `/ajax/server/list` → `/ajax/server?get=` → server iframe
  (Abyss/vibe/player) → MegaPlay-style `/stream/getSources` → AES decrypt → master HLS + VTT.
  Supports up to 8 servers; implement bounded per-server probing and stage details. Needs RC4 +
  AES-256-CBC in Kotlin (`VidRockScraper` has an AES-GCM precedent).
- **Reanime** (`reanime.wtf` + `flixcloud.cc`) — **parked (verified 2027-01-02):** token flow
  required Cloudflare Turnstile and the FlixCloud embed returned 404 from this network; revisit
  only if it becomes accessible without bypassing CAPTCHA. Original notes: ARM → AniList id →
  `/api/flix/{anilistId}/{ep}` → server embeds → `flixcloud.cc/d/{aid}/__data.json` (SvelteKit
  devalue array: fileId, base, token JWT) → `<base>/download/{fileId}?token=<jwt>` 302 to signed
  `dl.spacedl.top` MKV. Sub/dub share one dual-audio MKV (BD/DVD rips, often 1 GB+). JWT carries
  client IP, so it must stay on-device and never go through a proxy. Test MKV seek/track switching
  on Hisense A71F before shipping; classify as `mkv` direct with size/quality/resolution metadata.
- **AnimeWorld** (`watchanimeworld.one`): Hindi/multi-audio; WordPress + AJAX season/episode flow
  with AbyssPlayer / Zephyr extractors, `enc-dec.app/api/dec-abyss`, `fetch.1proxy.workers.dev`
  subtitle wrapper, and `meatusbyway.cfd/cuid/` cookie. Upstream embeds minified provider bundles;
  highest maintenance and helper dependence. Live-test first; only port if reliable without
  Cloudflare-blocked helpers, otherwise leave as an optional QuickJS repo.
- **Parity audits only (already native in StreamFlow):**
  - `kickassanime.js` — compare subtitle/extra-server handling with our CatStream +
    legacy-HLS native scraper; port only gaps.
  - `animesalt.js` — exists on disk upstream but is absent from upstream `manifest.json`;
    compare embedded-vega coverage with our native AnimeSalt scraper; port only gaps.
  - `anizone.js` — native upgrade landed (see section 3).

**Integration for each ported provider:** add to `NativeScrapers.defaultProviders` (and
`ANIME_ONLY_IDS`), display name/description, budget ~20–28 s, `ScrapeErrorTracker` stage detail,
shared `HlsProbe`/`ScraperLanguage`, bounded `parallelUntil` concurrency, and `ScraperProbeTargets`
coverage (they automatically appear in Sources Hub). Extend `NativeScrapersTest` registry/outcome
cases. Fixed anime probe targets: JJK S01E01 (TMDB `95479`), S02E01 for season fallback.

### 2.2 QuickJS runtime gaps (only if importing plugins before native ports)

Upstream plugin files use the same `manifest.json` shape as `PluginManifestParser`, so loading is
mostly compatible, but:

- `polyfill.js` CryptoJS is hash-only (`MD5/SHA1/SHA256`, Hex/Base64/Utf8). MegaPlay/Anikoto call
  `CryptoJS.AES.decrypt`, `mode.CBC`, `pad.Pkcs7`, `enc.Hex.parse`, `enc.Base64.parse`; Anikoto also
  needs RC4. Add a Kotlin-native AES-CBC/PKCS7 + RC4 binding exposed through the polyfill (or a
  tested minimal crypto-js subset) and known-vector tests.
- Audit the Jsoup-backed `cheerio` shim against selectors/APIs used by
  `animeworld.js`, `animesalt.js`, `kickassanime.js` (`.find`, `.attr`,
  `.text`, `.each`, `.first`, `.last`, `.eq`, `.length`, `.html`, `.parent`, `.children`, `.next`,
  `.prev`); extend and add fixture tests where missing.
- `fetch` bridge already covers headers/method/body/status/json/text/arrayBuffer and
  `AbortController`; verify plugin byte caps/timeouts and `Content-Type` handling.
- `QuickJsPluginRuntime` currently passes numeric TMDB id + season/episode (null season for movies).
  The plugins' `kitsu:/anilist:/mal:/anidb:` branches only matter if StreamFlow later supplies those
  IDs; numeric TMDB works through ARM.
- If the plugin repo is hosted for testing, keep it opt-in and avoid duplicate entries alongside
  native providers.

### 2.3 Remaining Source orchestration ideas from upstream `NativeScrapers` (medium / evaluate)

StreamFlow's `SourceResolver` is already more advanced in most respects: bounded semaphores,
priority sort + score boost, transient-error retry, `isLastResort`, `supportsEmptyRetry` hook,
progressive publishing, circuit breaker, single-flight request resolution. Do **not** replace it
with upstream's `stream()`; only cherry-pick ideas that solve measured problems. Staggered launch
landed (see section 3); remaining candidates:

- **Empty-result second pass:** upstream re-asks providers that returned empty once after the first
  round finishes, bounded (`4` at once, `12 s`). StreamFlow has `supportsEmptyRetry` but native
  providers leave it false. Enable only for providers with a measured transient-empty pattern, use
  the retry pool + `RETRY_LIMIT_MS`, and never treat a fixed-target no-match as provider failure.
- **Priority-tier hold-back:** upstream holds lower-tier results up to `7 s` until priority
  providers finish, so fast MovieBox results cannot win auto-play over HdHub. StreamFlow publishes
  immediately (good for the Sources UI) and only boosts priority scores. If on-device testing shows
  auto-play selecting a fast lower-tier source before HdHub/CNCVerse finish, hold only auto-play
  selection (not the progressive source list) for a few seconds or until priority providers settle.
- **Not needed:** upstream sequential mode / `stopAfterFirstResult`, its string-based
  `isPriorityTier`, its season-presence anime check (`isAnimeTmdbOrNull` in StreamFlow is newer and
  fixes long-running `media=TV`, no-season entries), and its Torrentio handling (already covered by
  `isLastResort`).

### 2.4 Optional plugin/anime ID + provider preference ideas (lower priority)

- **Absolute anime episode rules** (`PluginEpisodeRequestRules` upstream): when an ID is
  `kitsu:/mal:/anilist:/anidb:` with `id:episode`, force `season = null` + absolute episode and match
  flat episode lists; with a real season, require exact `(season, episode)` (no episode-only
  fallback). Useful if catalog/deeplinks start supplying anime tracker IDs; otherwise park.
- **Preferred provider memory** (`PluginProviderPriority` upstream): remember the most-played
  provider per series/next episode (binge group or bounded play stats), run the preferred provider
  first and others only as fallback. Not a scraper port; evaluate as a UX feature later.

### 2.5 Do not port

- Upstream's unused legacy native scrapers `MovyScraper`, `WingScraper`, `NetMovieScraper`,
  `Movies4uScraper` (defined in upstream sources but absent from the active provider list);
  only revisit if live-verified against current sites.
- Upstream's full stream orchestration (see 2.3).
- Upstream's `isAnimeTmdb` season-null detection (already superseded by `isAnimeTmdbOrNull`).
- A second `SiteDomains` implementation (already ported; harden it per section 1 instead).

**Verification for section 2:** local mock-server unit tests per scraper (decrypt vectors,
season/cour selection, subtitle/audio/quality parsing, failure isolation), extend
`NativeScrapersTest`, run `gradlew.bat testDebugUnitTest lintDebug assembleDebug`, then live JVM
probe and phone-emulator/Hisense playback (Reanime MKV if it becomes accessible). Update `AGENTS.md`, `Plan.md`,
`docs/SCRAPER_GUIDE.md`, `docs/ARCHITECTURE.md`, and third-party notices.

## 3. Landed since this file was first drafted (pruned from backlog)

- **AniZone native scraper upgrade** (`AniZoneScraper.kt`, `AniZoneScraperTest.kt`):
  TMDB/prefixed tracker IDs via ARM, AniList GraphQL titles/year with Kitsu REST fallback,
  explicit or sorted-entry season/cour selection, alias/year/base-title matching, JS-string
  embedded JSON parsing, deduplicated English-first subtitle tracks, HLS master probe for quality
  and multi-audio labels (`Auto`/`Japanese` fallback), UA-only playback headers, bounded lookup
  caches with `bypassCache`, and stage failure details. `anizone.to` itself did not resolve on
  2027-01-01 (directory listing marks it offline), so live end-to-end playback waits for the site;
  ARM, AniList, and Kitsu endpoints were live-verified.
- **Staggered provider launch** (`SourceResolver.kt`, `SourceResolverTest.kt`): regular providers
  start at `index * 30 ms` in sorted priority order (delay outside per-provider budgets) to reduce
  burst rate limits such as CNCVerse HTTP 429. Configurable via `providerStaggerMs`.
- **`THIRD_PARTY_NOTICES.md`** added for upstream GPLv3 references, cb-providers, and CloudStream attribution.
- KickAssAnime CatStream player manifest extraction + legacy HLS fallback.
- AniKage raised budgets/timeouts, short-lived stage caches, stage failure details, no-match
  separation.
- Internet Archive (`streamflow-archiveorg`) native movies provider with metadata/rights filtering,
  direct MP4/WebM/OGV/M4V ranking, sidecar subtitles, number-word matching.
- Sources Hub diagnostic-only direct smoke probes, health badges/details, auto-probe cache, forced
  refresh, Torrentio `Skipped · Debrid not configured`, `clearDiagnostics()` preserving breaker
  state.

See `AGENTS.md` and repo `Plan.md` for current implementation details and verification state.
