# Changelog

User-facing release notes for StreamFlow. Every tagged release (`vX.Y.Z`) must include a matching section below before publishing.

## v0.17.6

- Added the Vidy native source (movies, TV, and anime) with manifest-resolved quality, audio, and subtitle metadata.
- Fixed subtitles end-to-end: English subtitles enabled by default, ISO-639-2 language mapping (`eng`/`hin`/`spa`/etc.), Punkflix direct JSON VTT support with broken HLS duplicate filtering, full tracks prioritized over SDH/Forced, OpenSubtitles FPS/format/split-release ranking, and live **Subtitle Sync** (`-0.5s` / `Reset` / `+0.5s`) controls in the player CC dialog.
- Upgraded the mobile native video player: **Volume on the left / Brightness on the right** vertical swipe gestures (with top/bottom edge guards and thumb-opposite gauge alignment), smooth custom `Canvas` timeline scrubber with a larger `44 dp` touch target, and reliable auto-hiding of both the top status/notification bar and bottom navigation bar (including on rotation to landscape and refocus) while bottom controls continue sliding smoothly up and down with the nav bar.
- Fixed Details scroll and season-row freezes when navigating repeatedly through **You May Also Like** by isolating per-title list/nested-scroll/season states, fixing synchronous pull-to-stretch gesture handling, and debouncing artwork cache persistence off the main thread.
- Improved subtitles across all sources by forwarding per-track HTTP headers (`AniKage`, `Vidy`, `Punkflix`, `AniZone`, `VidLink`) in 3-tier host-scoped routing, treating `und`/`unk` placeholders as unknown so label fallback runs, parsing multi-word labels (`English SDH`/`CC`/`Forced`), prioritizing full tracks over SDH/Forced globally, fixing MovieBox caption fallback labels, and adding readable labels/MIME inference for CNCVerse subtitles.
- Replaced automatic Sources tab probing with an on-demand **Ping All** button to prevent unnecessary rate limits (`HTTP 429`) before playback.
- Fixed real-phone Sources drawer cutoff and scrolling by moving it into the main window with symmetric rounded corners above 3-button and gesture navigation bars, and matched Android system bars to the active theme.
- Refined mobile Details with full-width **Play** alongside Watchlist, Trailer, and Info circles (plus a live flipping `1080p` / `Multi-Audio` badge to prevent clipping) and **Sources** below.
- Switched the **Trailer** button to open directly in the native YouTube / SmartTube app, eliminating WebView Error 153.
- Expanded Discover with dedicated streaming-platform and global shelves (Netflix, Prime Video, Apple TV+, Disney+, Max, Hulu, Crunchyroll, Anime Series, Korean Dramas, and Bollywood & Hindi) and balanced curation.
- Improved artwork and UI smoothness: Metahub logo fallback, single-reveal clean Details hero with focus/viewport prefetch, smoother mobile bottom tab bar glide, theme-aware typography, and fixes across TV focus, sidebar Back handling, Trakt scrobbling, backup export, live stream re-sorting, and scraper reliability.

## v0.17.5

- Added more native streaming sources and reliability improvements (including VidRock, VidLink, KickAssAnime, AniKage, AniZone, MegaPlay, and Internet Archive), plus merged provider labels so duplicate sources show all contributing providers and conflicting headers stay isolated.
- Improved movie and TV Details source loading to avoid restarting or wiping found sources when metadata finishes loading.
- Upgraded mobile and TV navigation smoothness with a draggable spring-powered floating bottom tab bar, pure AMOLED black TV sidebar with gliding highlight, smooth top filter scrolling, and Compose stability configuration.
- Enhanced movie and series Details with parallax portrait hero artwork on mobile, tap-to-expand synopsis, Play button quality badge while loading, larger Play than Sources sizing, larger You May Also Like posters, and episode loading skeletons instead of the offline stepper flash.
- Added smooth circular loading transitions on action buttons and full-turn spinning Refresh icons across Discover, Sources Drawer, and Sources Hub.
- Added typo-tolerant fuzzy search so misspelled movie and series titles return closest matches instead of empty results.
- Added subtle press-scale feedback, shimmer/pulse loading skeletons, and high-refresh-rate UI support on capable phones.
- Added automatic browser fallback from the native player on unplayable streams and refined Discover Categories cards and TV scroll smoothness.

## v0.17.4

- Fixed TV Back navigation from movie/show details so focus returns to the exact poster you opened instead of jumping back.
- Improved Movie & TV Details layout so the full backdrop poster, synopsis, and Play button fit cleanly on TV screens, with smoother stepping down to Episodes and You May Also Like.
- Smoother D-pad focus animations and faster scrolling across Discover, Hero, and Details on both TV and mobile.
- Optimized the Hero banner (isolated page updates, merged fades, paused auto-rotation when off-screen, right-sized artwork, and cleaner mobile Continue Watching layout).
- Refreshed the Native Video Player with crisp vector seek/play HUD icons, accumulated rapid seek indicators (`+20s`, `+30s`), compact single-screen controls (no sideways scrolling), and top-right Aspect / External / Lock buttons.
- Added a **Next Ep** button for series episodes and a **Better Server** highlight that jumps straight to the highest-ranked available backup server.
- Fixed Continue Watching resume failures and stuck error popups by verifying native-compatible streams before playback, attaching live fallback servers on resume, and auto-focusing error dialog actions for D-pad navigation.
- Fixed multi-audio detection false positives and added readable audio track labels in the Audio picker.
- Eliminated the brief black-to-charcoal flash on app launch.
