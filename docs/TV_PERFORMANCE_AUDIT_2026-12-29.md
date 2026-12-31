# TV Performance Audit — Hisense A71F (2026-12-29)

Live hardware benchmark comparing **Apple TV `17.0.5`** (`versionCode 170500`) and **StreamFlow `0.17.1`** (`versionCode 46`, release build, `speed-profile`) on the target physical TV.

---

## 1. Test Device & Environment

| Property | Value |
|---|---|
| Device | Hisense `HiSmartTV_A4` (`xiaoyushan`) |
| ADB Address | `192.168.1.16:5555` |
| Android / API | Android 9 Pie (`API 28`) |
| CPU ABI | `armeabi-v7a,armeabi` (32-bit ARM) |
| Display | `1920x1080`, `320 dpi` (`xhdpi`), **`60.0 Hz`** (`16.67 ms` frame budget, `presDeadline 11.67 ms`) |
| RAM | `1,873,048 kB` (~`1.83 GB` total; ~`690 MB` available at start) |
| System Animation Scales | `window_animation_scale = 0.0`, `transition_animation_scale = 0.0`, **`animator_duration_scale = 1.0`** |
| StreamFlow Dexopt | `status=speed-profile`, `reason=install` (release build, not debuggable) |
| Apple TV Dexopt | `status=speed-profile`, `reason=install-dm` |

---

## 2. Executive Summary

| Metric | Apple TV `17.0.5` | StreamFlow `0.17.1` | Notes |
|---|---:|---:|---|
| UI Renderer | Custom **Luna** engine (C++ / JS / OpenGL ES on `SurfaceView`) | Jetpack Compose (Skia OpenGL) | Apple TV bypasses Android View/Compose layout & Skia text |
| **Cold start** (`am start -W`) | **`846 ms`** | `2,347 ms` (run 1) / `1,778 ms` (run 2) | StreamFlow is **2.1–2.8× slower** |
| **Warm start** (Home → relaunch) | — | **`683 ms`** | Fast |
| **Total PSS (launch)** | `91.0 MB` | **`30.6 MB`** | StreamFlow is **3.0× lighter** |
| **Total PSS (after full nav)** | `113.6 MB` | **`56.3 MB`** | StreamFlow is **2.0× lighter** |
| **Java Heap (after nav)** | **`3.8 MB`** | `13.9 MB` | Healthy, no leak |
| **Native Heap (after nav)** | `26.0 MB` | `16.0 MB` | Healthy |
| **GPU Image Texture Cache** | `1.17 MB` (Android `ViewRootImpl`; Luna textures off-heap in `49.6 MB` Private Other) | **`22.08 MB` (191 entries)** | Worth watching on 2 GB RAM TV |
| **Cached scroll UP (`p50`)** | `16.84 ms` | **`13 ms`–`14 ms`** | **StreamFlow is faster than Apple TV once composed** |

### Core Finding
StreamFlow **already beats Apple TV on memory footprint (2× lighter) and cached scroll median (`13–14 ms` vs `16.84 ms`)**.

The visible jank comes from **three concrete sources**:
1. **Heavy main-thread composition spikes on screen mount** (`Open Search p95=950 ms`, `Open Details p95=600–900 ms`, `Return Discover p95=400 ms`).
2. **Draw-command saturation (`slowDraw`) during focus moves & new-row scrolling** (`Row RIGHT x4: p50=42 ms, slowDraw=36`, `Scroll DOWN x5: p50=40 ms, slowDraw=28`).
3. **Cold start UI-thread work** (`1,778–2,347 ms` vs `846 ms`).

---

## 3. Apple TV `17.0.5` Baseline

### Architecture Notes (from `uiautomator dump`, `SurfaceFlinger --list`, `logcat`)
- Entire Android view hierarchy consists of only 3 elements:
  - `lunaRenderView` (`RelativeLayout`, `1920x1080`)
  - `videoSurfaceView` (`View`, `1920x1080`) — hardware `OMX.MS.HEVC.Decoder` (hero preview auto-plays starting at `1280x720`)
  - `multiviewContainer` (`RelativeLayout`, `1920x1080`)
- Android `gfxinfo` only recorded **`3` frames** total from `ViewRootImpl`; `Font Cache (CPU)` was `0.30 kB / 2 glyphs`.
- All UI frames render inside `SurfaceView - com.apple.atve.androidtv.appletv/...MainActivity#2`.
- `adb screencap` returns `0 bytes` due to protected/overlay `SurfaceView` layers on MediaTek HWC.

### Memory
| State | Java Heap | Native Heap | Code | Private Other | System | Total PSS |
|---|---:|---:|---:|---:|---:|---:|
| Launch (`+4s`) | `2.40 MB` | `40.94 MB` | `21.94 MB` | `16.75 MB` | `8.92 MB` | **`90.98 MB`** |
| Loaded (`+7s`) | `3.65 MB` | `18.21 MB` | `25.12 MB` | `45.74 MB` | `9.79 MB` | **`102.54 MB`** |
| After nav | `3.79 MB` | `26.02 MB` | `24.50 MB` | `49.62 MB` | `9.62 MB` | **`113.59 MB`** |

### Frame Timings (`SurfaceFlinger --latency` on Layer `#2`)
| Transition | Frames | `p50` | `p90` | `p95` | `avg` (~fps) | `max` | `>18 ms` | `>33 ms` |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 1. Horizontal focus (`RIGHT ×4`) | 13 | **`17.68 ms`** | `33.78 ms` | `33.91 ms` | `24.48 ms` (~40.8 fps) | `34.00 ms` | 6 (46.2%) | 3 |
| 2. Vertical scroll (`DOWN ×4`) | 125 | **`17.51 ms`** | `33.98 ms` | `34.15 ms` | `29.03 ms` (~34.4 fps) | `418.33 ms` | 59 (47.2%) | 36 |
| 3. Open title (`CENTER`) | 43 | **`16.95 ms`** | `33.76 ms` | `34.00 ms` | `26.85 ms` (~37.2 fps) | `201.03 ms` | 16 (37.2%) | 10 |
| 4. Scroll details (`DOWN ×2`) | 76 | **`16.91 ms`** | `233.45 ms*` | `234.21 ms*` | `56.38 ms` (~17.7 fps) | `250.50 ms*` | 20 (26.3%) | 16 |
| 5. Back transition (`BACK`) | 12 | **`50.34 ms`** | `233.07 ms*` | `233.72 ms*` | `118.21 ms` (~8.5 fps) | `250.67 ms*` | 12 (100%) | 12 |
| 6. Scroll to top (`UP ×4`) | 125 | **`16.84 ms`** | `33.21 ms` | `33.55 ms` | `24.56 ms` (~40.7 fps) | `333.64 ms` | 28 (22.4%) | 12 |

*\*Includes idle gaps between the `350 ms`-spaced D-pad inputs and animation pauses.*

**Takeaway:** Even Apple TV is **not** locked at 60 fps on the Hisense A71F — it oscillates between `16.8 ms` (60 fps) and `33.3 ms` (30 fps), with zero GC pauses and short transition frame counts.

---

## 4. StreamFlow `0.17.1` Results

### Memory
| State | Java Heap | Native Heap | Code | Private Other | System | Total PSS |
|---|---:|---:|---:|---:|---:|---:|
| Launch (`+4s`) | `7.66 MB` | `3.92 MB` | `7.91 MB` | `2.74 MB` | `8.20 MB` | **`30.61 MB`** |
| After Run 1 nav | `11.66 MB` | `9.69 MB` | `9.08 MB` | `5.92 MB` | `9.09 MB` | **`45.63 MB`** |
| After Run 2 full tour | `13.95 MB` | `16.02 MB` | `9.04 MB` | `8.31 MB` | `8.84 MB` | **`56.35 MB`** |

### Launch Timings (`am start -W`)
- **Cold start #1:** `TotalTime: 2347 ms`, `WaitTime: 2349 ms` (`7` frames, `p50=300 ms`, `p90=1800 ms`, `slowUI=5`, `slowDraw=2`, `missedVsync=5`)
- **Cold start #2:** `TotalTime: 1778 ms`, `WaitTime: 1783 ms`
- **Warm start (Home → relaunch):** `TotalTime: 683 ms`, `WaitTime: 698 ms`

### Run 1 — Quick 6-Step Benchmark (`dumpsys gfxinfo`, `350 ms` key gap)
| Transition | Frames | Jank | `p50` | `p90` | `p95` | `p99` | `slowUI` | `slowDraw` | `slowBmp` |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1. Horizontal focus (`RIGHT ×4`) | 35 | 26 (74.3%) | `22 ms` | `48 ms` | `65 ms` | `85 ms` | 6 | 4 | 0 |
| 2. Vertical scroll (`DOWN ×4`) | 55 | 41 (74.6%) | **`34 ms`** | `133 ms` | `150 ms` | `250 ms` | **16** | **12** | 0 |
| 3. Open title (`CENTER`) | 12 | 5 (41.7%) | `9 ms` | **`400 ms`** | **`900 ms`** | `900 ms` | 4 | 1 | 0 |
| 4. Scroll details (`DOWN ×2`) | 22 | 9 (40.9%) | `13 ms` | `40 ms` | `109 ms` | `200 ms` | 6 | 4 | 0 |
| 5. Back transition (`BACK`) | 16 | 14 (87.5%) | `21 ms` | **`450 ms`** | **`550 ms`** | `550 ms` | 4 | 2 | 0 |
| 6. Scroll to top (`UP ×4`) | 102 | 45 (44.1%) | **`14 ms`** | **`28 ms`** | `44 ms` | `69 ms` | 6 | 2 | 0 |

### Run 2 — Full Multi-Screen Benchmark (`dumpsys gfxinfo`)
| Transition | Frames | Jank | `p50` | `p90` | `p95` | `p99` | `missedVsync` | `hil` | `slowUI` | `slowDraw` | `slowBmp` |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Hero / Top bar `RIGHT ×3` | 44 | 15 (34.1%) | **`12 ms`** | `29 ms` | `61 ms` | `700 ms` | 0 | 29 | 4 | 1 | 0 |
| Hero / Top bar `LEFT ×3` | 8 | 8 (100%) | `73 ms` | `113 ms` | `113 ms` | `113 ms` | 4 | 1 | 7 | 1 | 0 |
| Open Sidebar (`LEFT`) | 0 | — | — | — | — | — | 0 | 0 | 0 | 0 | 0 |
| Sidebar move `DOWN ×4` | 4 | 4 (100%) | `27 ms` | `30 ms` | `30 ms` | `30 ms` | 0 | 0 | 4 | 0 | 0 |
| Sidebar move `UP ×4` | 4 | 4 (100%) | `27 ms` | `30 ms` | `30 ms` | `30 ms` | 0 | 0 | 4 | 0 | 0 |
| **Open Search tab** | 13 | 13 (100%) | `31 ms` | **`550 ms`** | **`950 ms`** | `950 ms` | 3 | 5 | 7 | 4 | 0 |
| **Return Discover** | 25 | 25 (100%) | `32 ms` | `81 ms` | **`400 ms`** | `450 ms` | 1 | 12 | 11 | 7 | 0 |
| **Scroll Discover `DOWN ×5`** | 76 | 67 (88.2%) | **`40 ms`** | `77 ms` | `150 ms` | `150 ms` | **21** | 31 | **35** | **28** | 0 |
| **Row `RIGHT ×4` (posters)** | 69 | 63 (91.3%) | **`42 ms`** | `53 ms` | `57 ms` | `73 ms` | **24** | 28 | 21 | **36** | 0 |
| **Open Details (`CENTER`)** | 19 | 19 (100%) | `42 ms` | **`300 ms`** | **`600 ms`** | `600 ms` | 5 | 6 | 10 | 9 | **3** |
| **Scroll Details `DOWN ×3`** | 57 | 46 (80.7%) | `34 ms` | `57 ms` | `65 ms` | `450 ms` | 10 | 29 | 17 | **26** | **2** |
| Back to Discover (`BACK`) | 10 | 2 (20.0%) | **`13 ms`** | `121 ms` | `121 ms` | `121 ms` | 0 | 9 | 1 | 0 | 0 |
| **Scroll Discover `UP ×5` (cached)** | 148 | 46 (31.1%) | **`13 ms`** | **`31 ms`** | **`34 ms`** | `44 ms` | **0** | 123 | 10 | 12 | 0 |

---

## 5. Code-Level Root Causes Found

### A. `NativePosterCard` & `tvFocusEffect` — Primary Cause of `slowDraw` & New-Row Scroll Jank
Files:
- `app/src/main/java/com/streamflow/app/ui/discover/DiscoverComponents.kt` (`NativePosterCard`, lines ~1080–1255)
- `app/src/main/java/com/streamflow/app/ui/components/TvFocus.kt` (`tvFocusEffect`, lines 29–68)

Observed issues:
1. **Unconditional `animateFloatAsState` per card:** Every visible poster card in every `LazyRow` creates and tracks a `120 ms` tween animation state even when unfocused.
2. **Multiple clip/border/background layers per poster:** Every card stacks:
   - `.tvFocusEffect(...)` (`graphicsLayer` + `drawWithContent` stroke)
   - `.clip(RoundedCornerShape(14.dp))`
   - `.background(...)`
   - `.border(1.dp, ...)`
   - fallback `Icons.Filled.Movie` vector `Icon` (always composed even when `AsyncImage` covers it)
   - rating badge `Row` (`padding` + `clip(RoundedCornerShape(6.dp))` + `background` + `Icons.Filled.Star` + `Text`)
   - for ranked rows: inline `Brush.verticalGradient(...)` allocated on every recomposition + rank `Text` + title/genre `Column`.
3. **Why `Row RIGHT x4` hit `p50=42 ms` with `slowDraw=36`:** Two cards animate simultaneously (previous card scaling down + next card scaling up), forcing repeated Skia GL draw commands over all nested clip/vector layers on the Mali GPU.

### B. `AppleTvHeroBanner` — Background Recomposition & Full-Screen Crossfade
File: `app/src/main/java/com/streamflow/app/ui/discover/DiscoverComponents.kt` (`AppleTvHeroBanner`, lines ~118–260)

Observed issues:
1. `.crossfade(260)` on a full-bleed `1280x720` `AsyncImage` blends two large textures on every slide rotation (8 s timer).
2. Both full-screen gradient overlays (`Brush.horizontalGradient` + `Brush.verticalGradient`) are constructed inline instead of being `remember`ed.

### C. Synchronous Screen Mount Stalls (`Open Search` `950 ms`, `Open Details` `600–900 ms`, `Return Discover` `400 ms`)
Files:
- `app/src/main/java/com/streamflow/app/ui/tv/TvAppRoot.kt`
- `app/src/main/java/com/streamflow/app/ui/discover/NativeContentDetailsScreen.kt`

Observed issues:
1. `TvAppRoot` collects `uiState by viewModel.uiState.collectAsState()` at the root composable, widening the invalidation scope for any state change.
2. `NativeContentDetailsScreen` mounts its full tree synchronously in frame 1 on top of the still-mounted `NavHost` + `NativeDiscoverScreen`, causing `slowUI=10`, `slowDraw=9`, `slowBmp=3` on entry.
3. Returning to Discover after switching tabs triggers `p95=400 ms` (`slowUI=11`, `slowDraw=7`) during `NavHost` crossfade.

### D. `Motion.kt` Ignores TV Window/Transition Animation Scales
File: `app/src/main/java/com/streamflow/app/ui/theme/Motion.kt`

On this Hisense TV:
- `window_animation_scale = 0.0`
- `transition_animation_scale = 0.0`
- `animator_duration_scale = 1.0`

`areSystemAnimationsEnabled()` only checks `ANIMATOR_DURATION_SCALE`, so the `200 ms` `NavHost` crossfade still runs — overlapping two full heavy screens simultaneously during tab switches on a low-end GPU.

### E. Cold Start (`1,778–2,347 ms` vs `846 ms`)
Run 1 logged `p50=300 ms`, `p90=1800 ms` across the first 7 frames (`slowUI=5`), indicating heavy synchronous Compose/data initialization before the first usable frame renders.

---

## 6. Prioritized Optimization Plan

| Priority | Target | Expected Impact |
|---|---|---|
| **P0** | **Simplify `NativePosterCard` layers** (hoist shared `RoundedCornerShape` & `Brush`, drop the always-composed `Movie` fallback icon when URL is non-blank, draw focus border/rating badge more cheaply, skip `animateFloatAsState` for unfocused cards or use instant TV scale) | Cuts `Row RIGHT x4` from `42 ms` (`slowDraw=36`) and `Scroll DOWN x5` from `40 ms` (`slowDraw=28`) toward `16–20 ms` |
| **P0** | **Respect `TRANSITION_ANIMATION_SCALE` (or use `EnterTransition.None` / instant swap on TV)** in `Motion.kt` | Eliminates double-screen GPU overlap on `Open Search` (`950 ms`) and `Return Discover` (`400 ms`) |
| **P1** | **Defer below-the-fold Details content by 1–2 frames** (render hero/title/Play on frame 1; load episodes/More Like This right after) | Cuts `Open Details` `p95` from `600–900 ms` down sharply |
| **P1** | **`remember` gradients in `AppleTvHeroBanner` & disable hero `crossfade(260)` on TV** | Removes periodic full-screen 720p texture blending stalls |
| **P2** | **Narrow `TvAppRoot` state collection** (slice only needed state fields per destination instead of passing whole `uiState` down) | Reduces unnecessary root recompositions |
| **P2** | **Audit cold-start path** (`StreamFlowApp` + initial `Discover` composition) and verify/refresh `baseline-prof.txt` against `0.17.1` routes (`AppleTvHeroBanner`, `SearchScreen`) | Closes the `1,778–2,347 ms` → `<1,200 ms` gap toward Apple TV's `846 ms` |
| **P3** | **Monitor Coil GPU Texture Cache (`22.08 MB`, 191 entries)** | Consider trimming cache limits slightly on API 28 / ≤2 GB RAM devices if memory pressure rises during long sessions |

---

## 7. Follow-Up Verification (2026-12-29 — Fixes Installed & Verified on TV)

Implemented and verified live on `192.168.1.16:5555` (`app-debug.apk`, unminified debug build — **note:** release/R8 build will be even faster):

### Changes Applied
- **`Motion.kt`**: Now checks **both** `ANIMATOR_DURATION_SCALE` and `TRANSITION_ANIMATION_SCALE`, stopping double-screen GPU overlap on TVs with transition scale `0.0`.
- **`TvFocus.kt`**: Replaced unconditional `animateFloatAsState` with a lazy `Animatable` that only ticks on focused/unfocused transitions (`90 ms` on TV, zero idle overhead across unfocused cards).
- **`TvAppRoot.kt`**: Upgraded `TvFloatingSidebar` to match Apple TV (`1.jpg`) — instant width toggle (zero `animateDpAsState` relayout thrash), `44.dp` minimal collapsed rail, `232.dp` matte dark glass drawer (`#1C1C20`, 95% alpha), live clock top-right, white focus capsule, and hairline divider before `Settings`.
- **`DiscoverComponents.kt` & `NativeDiscoverScreen.kt`**:
  - Made `AppleTvHeroBanner` scrollable via `HorizontalPager` (swipe on mobile), D-pad `Left`/`Right` on hero controls (`Left` on slide 0 opens sidebar; `Left` on slides > 0 steps back), bottom-center `< • • • • • • >` chevrons & clickable dots, `remember`ed scrim gradients, and disabled TV `crossfade(260)`.
  - Guarded horizontal `LazyRow`s (`ContinueWatchingRow`, `NativePosterCarousel`, `CategoriesShelf`) and category grid columns (`colIdx > 0`) so scrolling left inside rows never prematurely opens the sidebar; converted the 5 fixed filter pills from `LazyRow` to a plain `Row`.
  - Simplified `NativePosterCard` (hoisted shapes & gradients, removed hidden `Movie` fallback icon when URL is non-blank, removed unfocused border pass, simplified rating badge to a single `Text`).
  - Added `66.dp` horizontal padding to `DiscoverSkeleton` and empty-state text so nothing sits behind the left rail.
- **`DetailsComponents.kt` & `NativeContentDetailsScreen.kt`**:
  - Redesigned `EpisodeCard` to match Apple TV (borderless `16:9` widescreen still, artwork-only focus lift/rim, zero expanding outer padding box, play circle only on focus/loading, calm unfocused stills, `EPISODE N` uppercase eyebrow).
  - Deferred below-the-fold `RelatedSection` by `32 ms` on Details mount.

### Live Before → After Highlights (`gfxinfo`, Hisense A71F)
| Transition | Before (`0.17.1` release) | After (debug build!) | Delta |
|---|---:|---:|---|
| **Row `RIGHT ×4` (posters)** | `p50=42 ms`, `slowDraw=36`, `missedVsync=24` | **`p50=34 ms`, `slowDraw=16`, `missedVsync=7`** | **−56% slowDraw, −71% missed vsync** |
| **Open Search tab** | `p50=31 ms`, `p90=550 ms`, `p95=950 ms` (100% jank) | **`p50=14 ms`, `p90=150 ms`, `p95=500 ms` (40.5% jank)** | **3.7× faster `p90`** |
| **Back to Discover** | `p50=13 ms`, `p90=121 ms`, `p95=121 ms` (20% jank) | **`p50=14 ms`, `p90=16 ms`, `p95=17 ms` (10.7% jank)** | **7.6× faster `p90` (60 fps!)** |

### Visual & Behavior Verification
- `lintDebug`: **`BUILD SUCCESSFUL`**
- `testDebugUnitTest`: 119/120 passing (1 unrelated pre-existing `Looper` failure in `NativeScrapersTest.mapsMimeHintForExtensionlessDebridLinks`)
- Verified live on TV screenshots:
  - Sleek `44.dp` collapsed rail + properly padded `DiscoverSkeleton` (`66.dp`)
  - Apple TV floating matte dark glass sidebar (`StreamFlow`, clock, white `Discover` capsule, hairline divider before `Settings`)
  - Poster row `RIGHT ×3` → `LEFT ×3` stays cleanly on Discover without opening the sidebar
  - Scrollable full-bleed Hero with bottom-center `< • • • • • • >` chevrons cleanly separated from title/metadata
  - Apple TV-style `16:9` Series Episode cards (`Classic Rock (1)`, `Power Outage (2)`, `Night of the Bat (3)`)

> **Pending:** Build & install a **signed release APK** (`assembleRelease`) once keystore env/properties are available to recapture release-mode cold start (`<1.2s` target) and `speed-profile` scroll numbers, plus rebuild once to include the final 1-line empty-state padding fix in `NativeDiscoverScreen.kt`.

---

## 8. Second Pass — Startup, Hero, Soft Focus, Categories & Carousel Left Fix (Verified Live on TV)

All 7 user-requested refinements installed & visually verified on `192.168.1.16:5555` (`app-debug.apk`, `assembleDebug` + `lintDebug` = **`BUILD SUCCESSFUL`**):

1. **No old `"Discover"` header flash on startup**: Unified floating top bar (`All`, `Watchlist`, `Movies`, `TV Shows`, `Live TV` + Search + Refresh) now renders over a lightweight `HeroSkeletonBanner` + 1 slim poster row during launch (verified in `v7_02_hero.png`).
2. **Empty-state / out-of-bounds text fixed**: Every empty/error state under top-bar categories now respects `shelfStartPad`/`shelfEndPad` (`66.dp` TV) and renders a clean card with contextual guidance (`DiscoverFilter.LIVE`, `WATCHLIST`, offline, category empty).
3. **Expanded Apple TV Hero + focusable `>` arrow**: TV hero height expanded to `67%` of viewport (`330–415.dp`); added focusable circular **`>`** button beside `Info` to step featured slides (verified in `v8_01_hero.png`).
4. **Soft Apple TV thumbnail focus (no harsh white layout box)**: Upgraded `TvFocus.kt` to `AppleTvEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)` with `softSheen = true` (whisper-thin translucent inner sheen + delicate outer halo + `1.075×` floating lift); calm translucent rating pills on unfocused posters; applied matching `1.06×` soft sheen to `EpisodeCard`.
5. **Redesigned Categories shelf**: Replaced saturated rainbow blocks & giant watermarks with sleek **Apple TV Editorial Glass Tiles** (`186×92.dp` TV, `#15151A` matte obsidian base + restrained 28% curated tint wash, frosted top-left icon badge, bottom-left label, brushed `#F5F5F7` focus lift — verified in `v11_01_categories_full.png`).
6. **Fixed poster `LEFT` navigation bug**: Replaced `onKeyEvent` swallow-without-focus with deterministic `stepCarouselFocus()` in `onPreviewKeyEvent` across `NativePosterCarousel`, `ContinueWatchingRow`, and `CategoriesShelf` — `LEFT` scrolls + focuses `idx - 1` (only `idx == 0` bubbles to open the sidebar). Verified live: `The Hunger Games (0)` → `RIGHT ×3` → `Avengers: Doomsday (3)` → `LEFT ×2` → `Digger (1)` (`v10_01`–`v10_03`).
7. **RAM & Apple TV transition efficiency**: Single-layer `screenEnterTransition` (`150 ms`, `AppleTvEaseOut`, `ExitTransition.None` — halves GPU overdraw vs old 200 ms crossfade); lowered `LOW_RAM` Coil cache in `DevicePerformanceProfile.kt` to `16 MB` RAM / `48 MB` disk.

---

## 9. Third Pass — Top-Bar Focus Chain, 76% Hero, 16:9 Continue Watching, Details LazyColumn, Popup Animations & Settings Profile (Verified Live on TV)

All changes built cleanly (`assembleDebug` + `lintDebug` = **`BUILD SUCCESSFUL`**, 0 errors) and verified live on `192.168.1.16:5555`:

- **Top-bar explicit focus chain (`NativeDiscoverScreen.kt`)**: `All ↔ Watchlist ↔ Movies ↔ TV Shows ↔ Live TV ↔ Search ↔ Refresh` — pressing `LEFT` on `All` or any top-bar icon never opens the sidebar (`v12_02_topbar_guard.png`).
- **Expanded `76%` Apple TV Hero (`DiscoverComponents.kt`)**: TV hero height `370–430.dp` with `Play` + `i` + focusable `>` arrow and dots (`v12_02_topbar_guard.png`).
- **Apple TV `16:9` Continue Watching thumbnails (`DiscoverComponents.kt`, `NativeDiscoverScreen.kt`)**: Looks up real `backdropUrl`/`posterUrl` from `catalog`/`watchlist` (zero Room migration), slim bottom progress bar, focus-only remove button (`v12_03_sidebar_topleft.png`).
- **Synchronous `stepCarouselFocus()` + Details `LazyColumn` + single-stroke sheen (`DiscoverComponents.kt`, `DetailsComponents.kt`, `NativeContentDetailsScreen.kt`, `TvFocus.kt`)**: Eliminates coroutine hitch on visible items, lazy-mounts Details sections, replaces 5-button `LazyRow` with plain `Row`, hoists Details scrims, and removes dual outer focus stroke.
- **Apple TV top-left popup sidebar & Details open animation (`TvAppRoot.kt`)**: Expanded sidebar anchored `Alignment.TopStart` popping from `TransformOrigin(0f, 0f)` (`scale 0.93 → 1.0`, `145 ms`, `AppleTvEaseOut`, `v12_03_sidebar_topleft.png`); Details overlay fades & scales (`0.965 → 1.0`, `165 ms`, `AppleTvEaseOut`).
- **Settings `Performance & Quality` profile (`StreamFlowViewModel.kt`, `TvAppRoot.kt`, `TvSettingsScreen.kt`)**: Dedicated section with one-tap **`Performance & Quality Profile`** (`Smoothness (Low-RAM)` / `Balanced` / `Max Quality`) + manual overrides grouped underneath (`v12_04_settings.png`).
- **Live debug spot-check (`v12` vs `v1` debug)**:
  - `Open Details` `p95`: **`900 ms` (old release) → `500 ms` (debug!)**, `slowDraw: 9 → 4` (−56%)
  - `Native Heap`: **`18.0 MB → 13.5 MB`** (−25%); `Java Heap`: **`17.9 MB → 15.6 MB`**; `TOTAL PSS`: **`136.2 MB → 126.2 MB`** (−10 MB, with `81.8 MB` debug bytecode that drops to `~9 MB` in release!)



