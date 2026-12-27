# StreamFlow

A lightweight, universal native-first movie, TV, and streaming website browser for **Android TV** (primary: Android 9+, 2 GB RAM) and **Android smartphones** (secondary), packaged as a single universal APK.

## Key Features

- **Native Discover & Details**: Browse TMDB Trending/Popular/Top Rated, Open Cinema adaptive HLS streams, and user-supplied M3U playlists with Watchlist and Trailer support.
- **Media3 ExoPlayer**: Hardware-accelerated native playback with Quality, Audio, Subtitles, Speed, Aspect Ratio, Continue Watching, and bounded low-RAM buffering.
- **WebView Fallback & Embed Support**: Fullscreen HTML5 playback, TV D-pad Spatial Navigation, on-demand Pointer Mode for cross-origin iframes, ad/popup blocking, and `VIDsrc` / `SuperEmbed` embed integration.
- **External Player Picker**: Launch streams in VLC, MX Player, or Nova Video Player with forwarded HTTP headers.

## Documentation

- [Repository Architecture](docs/ARCHITECTURE.md) — Complete system architecture, workflows, Mermaid diagrams, and implementation status.
- [Project Plan](docs/PROJECT_PLAN.md)
- [Development Setup](docs/DEVELOPMENT_SETUP.md)
- [Testing Strategy](docs/TESTING_STRATEGY.md)

## Build & Test

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
.\gradlew.bat assembleDebug
```
