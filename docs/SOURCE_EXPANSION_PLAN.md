# StreamFlow — Source Expansion Plan (Vidy-First)

_Last updated: 2027-01-02_

This is the handoff plan for expanding StreamFlow's streaming sources. It records what was
researched, what was rejected, and the exact verification/implementation steps for the next AI.
See `AGENTS.md` and `Plan.md` for repository-wide conventions and status.

## TL;DR

- **Do not add CineJoy or CineLite as native sources.**
  - CineJoy is a private encrypted backend; only suitable as an optional Website bookmark.
  - CineLite has a real API, but playback requires a Cloudflare Turnstile clearance and its
    embed reuses providers StreamFlow already covers.
- **First candidate: the Vidy / Movy / Racz shared backend.** Treat the three frontends as one
  backend. Verify it first as a Go/No-Go gate.
- **Backups:** VidRift, CineSrc, and VidFast — only after playback + Android WebView/device +
  dedupe checks pass.
- **Do not add a new player engine.** StreamFlow already has Media3 + the WebView player +
  external-player handoff + native-to-web auto-fallback. If "fallback player" means another
  web embed, only add a verified, non-duplicate embed (not CineLite/CineJoy).
- **No source-expansion code has been implemented yet.** Only this plan file was added.

## Baseline (as of 2027-01-02)

- Latest release: `v0.17.5`, `versionCode = 50`.
- Native registry: 24 entries = 23 active native scrapers + Torrentio; NetMirror is commented
  out/disabled (code and tests retained).
  Active native order: CNCVerse, HdHub, VidRock, MovieBox, HDhub4u, 4KHDHub, VegaMovies,
  Hindmoviez, MoviesDrive, Punkflix, PurStream, 111477, MoveNerds, 4Movies, LMScript, DesiFlix,
  VidLink, KickAssAnime, MegaPlay, AnimeSalt, AniZone, AniKage, Internet Archive; Torrentio is
  last-resort.
- Web embeds (`EmbedProviderRegistry`): VidNest, VIDsrc, SuperEmbed.
- Duplicate guard: do not re-add any provider above or the following rejected duplicates:
  AllWish (MegaPlay backend duplicate), CineJoy, CineLite, wrappers around existing providers,
  and public AIOStreams/Comet/MediaFusion instances that are not turnkey.
- Product guardrails from `AGENTS.md`: no DRM/CAPTCHA/authentication/subscription/paywall
  bypass; TV is primary (Android 9, 2 GB RAM); cursor-free D-pad navigation with optional
  Pointer Mode; libmpv stays removed.

## Research Conclusions

### CineJoy — rejected as a source

Live inspection of `https://cinejoy.pk/watch/movie/550` (Fight Club) and
`/watch/tv/1396/1/1` (Breaking Bad S01E01) found:

- Internal API: `https://api2.wing.st`
  - `/servers` returns lanes `Light` (`4k: true`), `Nebula`, `Solara`, `Polaris`.
  - `/crush.wasm` and encrypted `POST /g` are used for resolution.
- `Light` resolves to `https://lightspeed.st/hls/<uuid>/1/master.m3u8` with
  360p/720p/1080p/2160p plus HDR/DoVi variants and `.png`-disguised segments.
- Headless Chrome reached `readyState=4` and continuously fetched video/audio segments.
- Subtitles: `https://subs2.wing.st/subtitles?type=movie&tmdb={id}`; URLs point to MovieBox
  (`mbpimages.chuaxin.com/movie_box/...`) and Stremio/OpenSubtitles (`subs5.strem.io`).
- Auxiliary hosts: `server2.wing.st`, `a.wing.st`.

**Decision:** do not reverse-engineer the obfuscated private backend. Optional Website bookmark
in Library/Websites only, if the user explicitly wants it.

### CineLite — has a real API, but Turnstile-gated; rejected as native

- `https://cinelite.xyz/` redirects to `https://cinelite.st/`.
- Web bundle: `https://cinelite.st/assets/index-CuN8-end.js`.
- API base: `https://api.mycinebackendfuckoff.site` (fallback `https://api.cinelite.xyz`).
- Playback endpoint:
  `GET /downloads?id={tmdbId}&type=movie|tv&title=...&year=...&season=...&episode=...`
  with header `x-cinelite-clearance`.
- Live tests on 2027-01-02:
  - `GET /downloads?id=550&type=movie&title=Fight%20Club&year=1999` → **403**
  - `GET /downloads?id=1396&type=tv&season=1&episode=1&title=Breaking%20Bad&year=2008` → **403**
  - Body: `{"success":false,"error":"Access denied: Cloudflare Turnstile verification required on cinelite.xyz.","code":"TURNSTILE_REQUIRED"}`
  - `GET /similar?title=Fight%20Club&year=1999&type=movie` → **200** open metadata.
  - `GET /api/dmca/list` → **200**.
- Clearance flow: Turnstile sitekey `0x4AAAAAAFPOg3GePmaV1utr`, action `stream`; token posted to
  `POST /api/turnstile/verify`; returned `clearance` is sent as `x-cinelite-clearance`.
- Embed: `https://embed.cinelite.st/assets/index-D7PwTD62.js`; uses
  `https://youcantkillme-bowmanfromcodbo1.world/vault` as a proxy and references
  `megaplay.buzz`, `vidnest.fun/hianime`, `cdn.4animo.xyz`, and Stremio addons.
- **Decision:** reject as a native source. Even as a manual WebView embed it adds Turnstile
  friction (bad on TV remote), a third-party proxy, and duplicates MegaPlay/VidNest/Stremio
  sources. Park unless the user explicitly wants a manual bookmark embed.

### Vidy / Movy / Racz — top candidate (needs verification)

- Treat `vidy.st`, Movy, and Racz frontends as one backend to avoid duplicate entries.
- Headless Chrome test on `https://www.vidy.st/movie/550`:
  - reached `readyState=4`, `currentTime` ~8 s, **1920×1080**, duration ~8348 s.
- Observed network hosts:
  - API: `api.wecollege.net` (`/miami/sources` observed), `db.wecollege.net`.
  - Media hosts: `moon.goldenkite.top`, `ultramoss.top`.
- **Next:** determine whether this is a clean direct API usable from native Kotlin, or only a
  JS/token-protected player. Full steps are in Phase 1 below.

### CineSrc — partial candidate

- `https://cinesrc.st/embed/movie/550` returned HLS from
  `https://nebula.bright67.online/hls/.../master.m3u8` with 1080p/720p variants and
  `playlist.jpg` / `init.mp4` paths.
- Did not reach `readyState=4` within 8 s in the first headless test; needs longer/device test.
- Naming overlap with CineJoy's internal `Nebula` lane exists but is **not proven** a shared
  backend; check dedupe before accepting.

### VidRift — partial candidate

- `https://embed.vidrift.net/embed/movie/550` exposes `/api/source/movie/550`.
- Initial `<video src>`: `https://bcdnt.hakunaymatata.com/resource/...mp4`.
- After play initiation: HLS from `api.nexora728.top/p/.../master.m3u8` with 480p video + EN
  audio.
- Did not reach `readyState=4` within 8 s in the first headless test; needs longer/device test.

### VidFast — API verified, WebView pending

- JVM checks returned HTTP 200 for:
  - `GET https://api.vidfast.vc/v1/servers`
  - `GET https://api.vidfast.vc/v1/availability/movie/{tmdbId}`
  - `GET https://api.vidfast.vc/v1/availability/tv/{tmdbId}/{season}/{episode}`
- Headless Chrome web player returned Cloudflare 403 from this network. Must test on Android
  WebView/device; do not bypass Cloudflare.

### Parked / rejected / unverified

- **KissKH:** episode extraction returns 403/empty without protected `kkey` flow. Park.
- **Reanime / FlixCloud:** token requires Cloudflare Turnstile; FlixCloud embed 404. Park.
- **TorrentsDB:** endpoints:
  - `https://torrentsdb.com/stream/movie/{imdbId}.json`
  - `https://torrentsdb.com/stream/series/{imdbId}:{season}:{episode}.json`
  - `https://torrentsdb.com/stream/series/kitsu:{id}:{episode}.json`
  Usable only as a Debrid-backed addon preset; cannot verify playback without Debrid/P2P
  support. Optional low-priority preset later.
- **Dead/blocked from this network:** MoviesAPI, VidKing, Videasy, VidLove, Screenscape (DNS
  failures); VidStuck (redirects to `zxcstream.com`); VidZee (520); Cinezo direct URL (403);
  FlixCloud embed (404); VidBolt/VidUp (Cloudflare 403); PStream/BingeAPI/Viduki loaded without
  video. Re-test only on a residential Android device/WebView if there is a specific reason.
- **Public AIOStreams / Comet / MediaFusion:** configuration-gated; not turnkey. Do not add.
- **Pluto TV / Plex:** official/legal services; region restrictions (Pluto tested as `RO`) and
  not equivalent direct scrapers for StreamFlow's catalog flow. Not in scope now.
- **FMHY `/video` audit:** raw Markdown has ~39 sections / ~994 bullet links (around 79 stream
  aggregators, 36 multi-server, 84 anime items). Most aggregators reuse the same provider pool
  and proprietary APIs; Free w/ Ads and Video Streaming are mostly official/legal services.
  Do not add wrappers.

## Fallback Player Decision

**Recommendation: do not add a new playback engine or libmpv.**

Existing playback/fallback already covers the need:

- Native direct sources: Media3 ExoPlayer (`NativeVideoPlayerScreen`, `Media3PlaybackController`).
- Website/embed sessions: browser WebView HTML5 player.
- Native → web player auto-fallback for browser sessions (`PlayerFallbackPolicy`) on hard
  errors/unsupported streams/audio-only or black-screen playback.
- External-player handoff picker (VLC / MX / Nova) for unsupported formats.
- Web embeds: VidNest, VIDsrc, SuperEmbed (VidNest first).

If "fallback player" means an additional **web embed**, only add one after it passes device
verification and dedupe. Do not add CineLite or CineJoy as fallback embeds. Do not create a
second fallback engine while Media3 + WebView + external handoff are working.

## Acceptance Criteria (all required)

A candidate is accepted only if:

1. **Playback works** for at least two movies and two TV episodes (e.g. Fight Club TMDB `550`,
   Dune: Part Two TMDB `693134`, Breaking Bad S01E01 TMDB `1396`/1/1, plus one anime target only
   if the provider claims anime support).
2. A clean playable stream (preferably 1080p+ where available) works through the app's actual
   path: native Media3 for direct HLS/MP4, or Android WebView for embeds.
3. Headers, subtitles, and audio tracks work (or degrade gracefully); HLS/DASH/MP4 MIME and
   extensionless manifests are handled through existing helpers.
4. **No duplicate backend:** final media URLs/hosts are compared against current providers and
   other candidates. If results are the same URLs/backend, reject or only merge attribution if
   it adds real value; do not add a wrapper as a new provider.
5. No DRM, login/account, paywall, CAPTCHA bypass, or anti-bot circumvention; public rate limits
   are respected.
6. Stable across repeated probes and a 48–72 hour recheck; domains/tokens do not immediately
   expire between requests.
7. Tests pass: focused unit tests, Gradle checks (`testDebugUnitTest`, `lintDebug`,
   `assembleDebug`), plus emulator/device smoke.
8. TV behavior is acceptable (D-pad + Pointer Mode only where needed; no blocking popups that
   break navigation).

## Phase 1 — Validate Vidy first (Go/No-Go gate)

Start here before editing app code.

1. **Capture the exact flow** for:
   - `https://www.vidy.st/movie/550` (Fight Club)
   - a second movie (Dune: Part Two, TMDB `693134` if available)
   - `Breaking Bad` S01E01 (TMDB `1396`)
   - one anime episode (for example Jujutsu Kaisen S01E01, TMDB `95479`) only if relevant.
2. Inspect `api.wecollege.net/miami/sources` and `db.wecollege.net` requests/responses:
   - Is there a plain REST call that returns HLS/MP4 URLs and subtitles?
   - Does it require JS execution, a token/WASM challenge, Cloudflare, or encrypted payloads?
   - If it requires bypassing JS/CAPTCHA/DRM, reject the native path.
3. Inspect returned HLS master, variant playlist, and actual media segments with
   `HlsProbe.parseHlsMaster`-equivalent checks:
   - quality variants, audio languages, subtitle tracks, token expiry, media hosts
     `moon.goldenkite.top` / `ultramoss.top`;
   - **media header enforcement:** capture the exact `Referer` / `Origin` / `User-Agent` (and
     cookies, if any) required on master, variant, and segment requests; verify whether missing
     or wrong headers fail and whether the headers StreamFlow would send succeed; note
     same-origin vs cross-origin subtitle requirements;
   - **segment/MIME handling:** fetch at least one live video/audio segment and compare its
     `Content-Type` header against actual bytes (TS/fMP4 magic); check for disguised extensions
     (`.png`/`.jpg`), extensionless URLs, or `application/octet-stream`; check `Range`/byte-range
     behavior and whether `Media3MimeTypes` / `Media3PlayerFactory` handle it natively or need a
     MIME override.
4. Dedupe: normalize final media URLs/hosts and compare against all current native/embed
   providers and the CineSrc/VidRift/VidFast candidates. If Vidy's URLs are already returned by
   an existing provider, reject or plan merge-only.
5. Re-probe on a second network/run and across movie + TV; check latency and budget needed.
6. Record results below and make a **GO / NO-GO** decision:
   - **GO native** if a clean direct API/HLS path passes the criteria.
   - **GO embed** only if player works reliably in Android WebView and TV pointer mode is usable.
   - **NO-GO** if token/DRM/CAPTCHA/JS-only cannot be handled cleanly or results duplicate.

### Vidy probe log

| Check | Result | Notes |
|---|---|---|
| Movie 550 playback screenshot/state | pending | headless Chrome: readyState=4, 1920×1080, ~8348 s |
| Second movie | pending | |
| TV S01E01 | pending | |
| API direct (no JS) | pending | `api.wecollege.net/miami/sources`, `db.wecollege.net` |
| HLS master/audio/subtitles | pending | hosts `moon.goldenkite.top`, `ultramoss.top` |
| Segment fetch / MIME / disguised extensions | pending | check Content-Type vs bytes (TS/fMP4), `.png`/`.jpg`/extensionless segments |
| Header enforcement on master/variant/segment | pending | exact Referer/Origin/UA; Media3 parity |
| Dedupe vs existing providers | pending | |
| Repeat probe / token expiry | pending | |
| Android WebView/device | pending | |

## Phase 2 — Validate backup candidates

Only after Phase 1 has a decision (or in parallel if time permits):

1. **VidRift:** re-test `https://embed.vidrift.net/embed/movie/550` for full playback with
   longer timeout; inspect `/api/source/movie/{id}` and TV endpoint; compare final hosts to
   existing providers; test Android WebView.
2. **CineSrc:** re-test `https://cinesrc.st/embed/movie/550` for playback and TV; check whether
   its `nebula.bright67.online` HLS overlaps CineJoy/CineLite or any existing provider; device
   test only if playback passes.
3. **VidFast:** test WebView/device player and API availability on TV episode; confirm streams
   are distinct from VidLink/VidNest; do not bypass Cloudflare.
4. **CineLite:** keep rejected unless user explicitly requests a manual Website bookmark.
5. Park KissKH, Reanime/FlixCloud, and other blocked candidates; do not spend implementation
   time on them until their access barriers change.

## Phase 3 — Implementation (only for accepted candidates)

Do one provider at a time; keep changes focused and test alongside code.

### If Vidy is a direct native API

- Add `VidyScraper.kt` (tentative provider id `streamflow-vidy`, display name `Vidy`) following
  existing `NativeScraper` patterns.
- Use shared `ScraperHttp` (stagger/retry/cache), `HlsProbe` (manifest parsing/quality),
  `ScraperLanguage` (audio/subtitle labels), `ScraperConcurrency.parallelUntil` if probing
  multiple servers, and `ScrapeErrorTracker` for stage diagnostics.
- Register in `NativeScrapers.defaultProviders` in a sensible priority position; add to
  `ANIME_ONLY_IDS` only if anime-only; update metadata/probe targets.
- Add local `TestHttpServer` unit tests covering parsing, movie/TV, headers, HLS quality,
  failure isolation, cache/bypass, and placeholder/dead link rejection.
- Extend `NativeScrapersTest` registry/order/outcome assertions.
- Ensure `SourceResolver` dedupe/merged source label works with any overlapping URLs.
- Update `ScraperProbeRunner` targets if needed so Sources Hub smoke probe covers the provider.

### If Vidy (or a backup) is embed-only

- Add only after WebView verification to `EmbedProviderRegistry` (and its URL builder/tests,
  likely `EmbedUrlResolverTest`).
- Verify pointer mode, fullscreen, popup/redirect handling, Back navigation, and TV remote
  usability on emulator/Hisense.
- Prefer at most one new embed unless the user explicitly wants more; avoid bloating the
  Sources drawer.
- Existing `PlayerFallbackPolicy`/BrowserScreen fallback should remain the safety net.

### Docs/notices for any accepted provider

- Update `THIRD_PARTY_NOTICES.md` if code/flow is adapted from upstream GPLv3 references or
  other sources.
- Update `docs/SCRAPER_GUIDE.md` / `docs/ARCHITECTURE.md` if architecture or adding guidance
  changes.
- Update `Plan.md` (concise living plan) and `AGENTS.md` handoff current-phase notes.
- Keep this file updated with probe logs and final decision.

## Phase 4 — Device & release verification

- Run `gradlew.bat testDebugUnitTest`, `gradlew.bat lintDebug`, `gradlew.bat assembleDebug`;
  report current `versionName`/`versionCode` when building APKs.
- Emulator checks: movie + TV playback, subtitles, audio tracks, source switching/failover,
  Sources drawer/Web Player, D-pad / Pointer Mode (TV).
- Hisense A71F checks when available (Android 9, 2 GB RAM): startup/playback, memory, D-pad.
- 48–72 h live recheck of domains/streams before considering stable.
- Release process (only when user is ready): bump version, add `CHANGELOG.md` section, build
  signed release, verify upgrade. Follow `AGENTS.md` GitHub Release rules.

## Open Decisions / Notes for Next AI

- Do not edit files under `integrations/` until Phase 1 Go/No-Go is recorded.
- Keep research probe artifacts out of the repo; clean temporary Chrome processes/profiles.
- For headless Chrome/CDP probes, use a local Chrome install with a temporary profile and avoid
  committing machine-specific install paths.
- Network environment is region-restricted (e.g. Pluto `RO`) and datacenter/headless traffic is
  blocked by some providers; use the residential Android device/WebView before final rejection.
- "Fallback player" question: recommendation is no new engine; only verified non-duplicate
  fallback embeds. Decide with the user before adding any extra Web Player.
- Optional low-priority later: TorrentsDB Debrid addon preset; no P2P/native playback path.
- CineJoy as a preloaded Website is optional only if user explicitly asks; it is not a source.
- `THIRD_PARTY_NOTICES.md` exists locally but is currently untracked in git; confirm whether to
  commit it with source/licensing changes (it is referenced by `AGENTS.md` and docs) instead of
  assuming it should stay untracked.

## Handoff Checklist

- [ ] Read `AGENTS.md`, `Plan.md`, and this file.
- [ ] Confirm no newer source-expansion changes exist in the working tree.
- [ ] Complete Phase 1 Vidy probe log with evidence and a GO/NO-GO outcome.
- [ ] If GO, implement only that provider with tests, then run verification commands.
- [ ] If NO-GO, move to Phase 2 backups and record the table updates here.
- [ ] Keep probe traffic respectful; never bypass CAPTCHA/DRM/login.
