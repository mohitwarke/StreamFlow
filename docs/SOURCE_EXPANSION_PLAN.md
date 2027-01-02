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
- **Decision — GO native for the Vidy / Movy / Racz shared backend.** Treat the three frontends
  as one backend (`streamflow-vidy`, display name `Vidy`). The direct API, local payload decrypt,
  HLS/MP4 playback path, headers, subtitles, and anime path passed the Phase 1 probe gate (see
  probe log below). Implementation followed in `VidyScraper.kt`; the phone-emulator Sources Hub
  probe (`Healthy · 13 links`) and actual Media3 playback passed on 2027-01-02, with the 48–72 h
  stability recheck and TV/Hisense pass still pending before release.
- **Backups:** VidRift, CineSrc, and VidFast are deferred unless Vidy device playback fails or a
  gap remains.
- **Do not add a new player engine.** StreamFlow already has Media3 + the WebView player +
  external-player handoff + native-to-web auto-fallback. If "fallback player" means another
  web embed, only add a verified, non-duplicate embed (not CineLite/CineJoy).
- **Source-expansion code implemented:** `VidyScraper.kt` (`streamflow-vidy`, one provider, curated
  movie/TV lanes + Vidy's Anikoto anime path) is registered in `NativeScrapers.defaultProviders`.
  No backups or CineJoy/CineLite are being added. Phone-emulator probe/playback passed on
  2027-01-02; the 48–72 h stability recheck and TV/Hisense pass remain release gates, while
  desktop JVM live API access to `/seed` and `/{lane}/sources` is still Cloudflare-WAF blocked
  (see the probe log below).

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

### Vidy / Movy / Racz — GO native (approved for implementation)

- Treat `vidy.st`, Movy, and Racz frontends as one backend (`streamflow-vidy`, display name
  `Vidy`) to avoid duplicate entries.
- Headless Chrome test on `https://www.vidy.st/movie/550`:
  - reached `readyState=4`, `currentTime` ~8 s, **1920×1080**, duration ~8348 s.
- **Flow:** `GET https://api.wecollege.net/seed?mediaId={tmdbId}` returns
  `{"seed":"...","ttlMs":30000}`. Then each lane is
  `GET https://api.wecollege.net/{lane}/sources?title=...&mediaType=movie|tv&year=...&tmdbId=...&imdbId=...&seasonId=...&episodeId=...&seed=...`.
  The API requires browser-like `User-Agent` + `Referer: https://www.vidy.st/` (and accepts
  `Origin: https://www.vidy.st` + JSON `Accept`); requests without those get Cloudflare 403.
  Payloads are a local client-side stream cipher (`mvm1` + `fmix32`/FNV/LCG keystream, base64url)
  — no external decrypt service, JS execution, login, DRM, or CAPTCHA bypass.
- **Curated movie/TV lanes for the native provider:** `miami` (master playlist, 4K/1080p/720p/480p
  + 24 sidecar VTT subtitles), `chicago`, `detroit`, `reno` (skip broken subtitle list),
  `seattle` (skip broken subtitle list), `phoenix`, `portland`, `munich` (German), `berlin`
  (direct MP4 when present; `title not found on kinoger` is a normal miss), `paris` (multi-audio
  with HLS-embedded fr/en audio + VTT subtitle renditions), and `mumbai` (multi-audio + VTT).
  Skipped lanes: `nashville` (DASH WebM), `austin`/`delhi` (IP-bound HLS plus HTTP 200
  `text/html` masters), `vegas` (slow/mixed Streamtape MP4), `cancun` (empty/500).
- **Anime path (included in the same Vidy provider, not a duplicate provider):**
  `GET https://anime.vidy.st/api/search?keyword=...&page=1` →
  `GET https://api.wecollege.net/anikoto/sources-id?providerId={slug}&episodeId={n}&dub=false`.
  The response has `mediaSources.sources` (10 HLS entries for Jujutsu Kaisen S1E1: Vidstream-2,
  HD-2, VidPlay at 1080p/720p/480p for SUB/DUB) and VTT subtitles on `mbph.warmsquare.top`.
  Anime media/subtitles are protected by the same `Referer: https://www.vidy.st/`; the subtitle
  URL is extensionless, so Vidy must declare `text/vtt` explicitly.
- **Headers/subtitles:** `Referer: https://www.vidy.st/` (plus Chrome UA) is sufficient for
  selected-lane manifests/variants/segments and subtitles; missing `Referer` returns 403 on the
  selected `warmsquare.top`/`goldenkite.top` hosts and on `mbph` subtitles. Media3's
  same-origin-family routing sees `sun*.warmsquare.top` and `mbph.warmsquare.top` as the same
  root (`warmsquare.top`) and sends video headers to subtitles. Paris subtitles are HLS-embedded
  `.vtt` renditions. Miami subtitles are same-host VTT and require `Referer`.
- **Dedupe:** grep of the app for `warmsquare`, `goldenkite`, `ultramoss`, `finepulfe`,
  `luixa456`, `morrisonisaac`, `playhq`, `ourmovie`, `wecollege`, `sun1.*`, and `sun2.*` found
  no matches outside docs; no current native/embed host overlap. Vidy's anime path overlaps
  Anikoto's source backend, but Anikoto is not implemented in StreamFlow yet, so this is a new
  provider rather than a duplicate wrapper; do not add a separate Anikoto provider later without
  checking overlap.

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
| Movie 550 (Fight Club) playback | PASS | Headless Chrome `readyState=4`, 1920×1080, ~8348 s; Miami 4 variants + master, Berlin direct MP4 1080p/720p/360p (HEAD 200 `video/mp4`, Range 206, ftyp bytes). |
| Second movie (Dune: Part Two, 693134) | PASS | 11 curated lanes returned in 3113 ms parallel; Miami master 4K 3840×2160, Chicago/Detroit/Reno/Seattle/Phoenix/Portland/Munich/Paris/Mumbai HLS; Berlin 500 `title not found on kinoger`. |
| TV S01E01 (Breaking Bad, 1396) | PASS | 11 curated lanes returned in 388 ms parallel; Miami 4K master; Chicago/Detroit/Reno/Seattle/Phoenix/Portland/Munich/Paris/Mumbai HLS; Seattle segments returned 400 upstream (lane remains lower fallback). |
| Second TV (Game of Thrones S01E01, 1399) | PASS | 1789 ms parallel: Miami/Chicago/Detroit/Reno/Seattle/Phoenix/Portland/Paris/Mumbai returned sources; Munich 500, Berlin miss. |
| Anime (Jujutsu Kaisen S01E01, 95479) | PASS | Vidy search → Anikoto `sources-id` 200: 10 HLS sources (Vidstream-2/HD-2 1080p masters; VidPlay 1080p/720p/480p SUB/DUB media playlists) + 10 VTT subtitles; One Piece S1E1 also 10 sources + 1 subtitle; Frieren search distinguishes Season 1, Season 2, and mini anime. |
| API direct (no JS) | PASS | Seed + lane requests direct over HTTP; local payload decrypt verified against live movie/TV responses. UA+Referer required for seed/API; no DB endpoint needed. |
| HLS master/audio/subtitles | PASS | Miami master 4K + 24 VTT on `moon.goldenkite.top`; Paris master 720p `fr`/`en` audio + 2–4 HLS subtitle renditions on `free.finepulfe.xyz`; Mumbai master 1080p 7 audio languages (`hi/en/ta/te/kn/bn/mr`) + 1 VTT on `sun1`/`mbph`; anime masters 1080p on `sun1`/`sun2`. |
| Segment fetch / MIME / disguised extensions | PASS | Moon/Lightcobra fMP4 (`video/mp4` `ftyp`/`moof`, Range 206); Chicago/Portland/Munich TS (`video/mp2t` or wrong `image/jpeg`, bytes `0x47` sync, Range 206); Detroit fMP4 (`styp` bytes despite `image/jpeg`, Range 200); Phoenix/Reno TS; Seattle Dune TS (`application/octet-stream`, Range 206) while Breaking Bad segments 400; Mumbai TS despite `text/html`/`application/javascript`; Paris TS Range 206; Berlin MP4 `ftyp`. No disguised `.png` segments. |
| Header enforcement on master/variant/segment | PASS | Referer-only succeeds on moon/sun selected hosts and mbph subtitles; no Referer returns 403. Paris segments/subs work with or without Referer. Media3 same-root routing covers `warmsquare.top` and `goldenkite.top` video→subtitle. |
| Subtitles | PASS with exclusions | Miami 24 VTT (ref 200, no ref 403); Mumbai 1 VTT (ref 200, body VTT despite `image/jpeg`/`text/html` Content-Type); Paris 2–4 HLS VTT renditions; anime 10 VTT via `mbph` (ref 200, no ref 403, extensionless URL → explicit `text/vtt`). Reno/Seattle subtitle lists excluded (Reno Cloudflare 451, Seattle playhq HTTP 400). |
| Dedupe vs existing providers | PASS | No host/backend overlap found in app source; Vidy anime backend is the future Anikoto path, not currently shipped. |
| Repeat probe / token expiry | PASS with follow-up | Repeated live probes returned fresh tokens across movie/TV/anime. Seed TTL 30 s; Miami playlist token timestamp issue+~6 h; segment `expires` issue+~3 h (inferred from timestamps, not waited out). 48–72 h stability recheck remains pending. |
| Android WebView/device | PASS (phone emulator, 2027-01-02) | Android 14 phone emulator (`emulator-5554`) with the actual app build: Sources Hub auto-probe for Vidy on Dune: Part Two (693134) reported **Healthy · 13 links · 9.5 s**; Details Sources for Dune: Part Three showed Vidy 1080p HLS/MP4 lanes (Detroit/Phoenix/Reno/Berlin, with `CC (1)` where present) alongside VidRock/MoveNerds/CNCVerse; selecting Vidy Detroit played real video frames in Media3 ExoPlayer. Live source resolution also auto-switched a VidRock playback session to a better Vidy 1080p source (`Better source found`). One earlier probe on the previous build returned `Vidy seed HTTP 403 · 3.2s` (transient WAF/rate-limit response); the subsequent on-device probe and details resolution succeeded without any evasion. TV/Hisense pass remains pending (TV AVD has no outbound data). |
| JVM implementation live probe (2027-01-02) | PARTIAL | Running the actual Kotlin `VidyScraper` on desktop JVM: anime path (`anime.vidy.st/api/search` → `api.wecollege.net/anikoto/sources-id` → `sun*.warmsquare.top` masters + `mbph` VTT) returned 10 HLS sources for Jujutsu Kaisen S01E01 (1080p SUB/DUB, 10 subtitles) in 2.5 s. However, `GET /seed` and `/{lane}/sources` return Cloudflare `{"error":"forbidden"}` HTTP 403 to desktop OkHttp and curl while Node's HTTP client receives 200 on the same paths with identical browser headers. OkHttp gets 403 on both HTTP/1.1 and HTTP/2, so this looks like a desktop TLS/network WAF response; no TLS-fingerprint or WAF circumvention was attempted. The phone-emulator gate above subsequently passed for movie/TV lanes. |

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

- **Phase 1 decision recorded: GO native for Vidy.** `streamflow-vidy` is implemented with curated
  movie/TV lanes + Vidy anime path and local `mvm1` decrypt verified against an independent JS
  vector. The phone-emulator gate passed on 2027-01-02 (Sources Hub probe `Healthy · 13 links ·
  9.5 s` for Dune: Part Two; Vidy 1080p HLS playback rendered real video in Media3 for Dune: Part
  Three). Desktop JVM still gets Cloudflare 403 on `/seed`/`/{lane}/sources`, and one early
  emulator probe also hit a transient `seed HTTP 403` before later passes succeeded — do not
  attempt TLS/WAF evasion. Remaining release gates: 48–72 h stability recheck and a TV/Hisense
  pass when network-capable hardware is available. If the 403 becomes persistent on Android,
  mark movie/TV lanes NO-GO from this network and decide between anime-only Vidy or Phase 2
  backups.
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

- [x] Read `AGENTS.md`, `Plan.md`, and this file.
- [x] Confirm no newer source-expansion changes exist in the working tree.
- [x] Complete Phase 1 Vidy probe log with evidence and a GO/NO-GO outcome (GO native).
- [x] Implement `VidyScraper.kt` + `VidyScraperTest.kt` (5 tests incl. independent JS cipher vector,
      local movie/TV/anime HTTP fixtures, error diagnostics); full `testDebugUnitTest` (280 tests /
      60 suites at that time; latest full run after the other working-tree features is **283 tests /
      61 suites, 0 failures**), `lintDebug` (0 errors / 33 warnings + 1 hint), `assembleDebug` pass.
- [x] Device smoke on phone emulator: Sources Hub probe `Vidy Healthy · 13 links · 9.5 s`, Details Sources resolved Vidy 1080p lanes, Vidy 1080p HLS played real video in Media3, and live source resolution auto-switched to Vidy
      (`Better source found`). 48–72 h live recheck and TV/Hisense device pass remain pending before release.
- [ ] If Vidy fails device verification (or 403 becomes persistent on Android), move to Phase 2 backups and record the table updates here.
- [ ] Keep probe traffic respectful; never bypass CAPTCHA/DRM/login.
