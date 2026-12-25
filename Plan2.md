# STREAMFLOW – COMPLETE DEVELOPMENT PLAN

## 1. Project Vision

Build StreamFlow, a lightweight universal streaming application (single APK for **Android TV** primary and **Android smartphones** secondary via runtime `DeviceFormFactor` detection) that combines a native-first streaming experience, a unified AndroidX Media3 ExoPlayer, and an optimized WebView fallback with hybrid D-pad/Pointer navigation.

The application should provide:

- A fully native Android TV & Smartphone interface (AMOLED Black default + Dark Slate theme).
- Unified native playback using AndroidX Media3 ExoPlayer (`SurfaceView` hardware decoding, live session header forwarding, Quality/Audio/Subtitle/Speed/Aspect controls, and Resume Position).
- Modular `ContentSourceAdapter` integration for legitimate, open, or user-supplied native sources (e.g., M3U/IPTV playlists, personal media servers, open/public APIs).
- Optimized **Lite Web Mode** and **Original Web Mode** WebView fallback (with ad/tracker blocking, smart D-pad + on-demand Pointer Mode) for third-party websites that require their original interface.
- Continue Watching, Watch History, Favorites, and Player/Subtitle preferences persisted locally via Room + DataStore.
- Efficient memory and CPU utilization tailored for lower-end 2 GB RAM Android TVs.

### Target Device

- Primary TV: Hisense A71F (43-inch, Android 9 Pie / API 28, 2 GB RAM, Mali-470 MP GPU, 16 GB storage / ~8 GB usable).
- Secondary target: Android smartphones (portrait & landscape touch UI in the same universal APK).
- Primary development environment: VS Code.
- Testing environment: Android Emulator on PC & physical Hisense Android TV / smartphone.

---

## 2. Technology Stack

| Component | Technology |
|---|---|
| Programming language | Kotlin |
| Build system | Gradle Kotlin DSL + Version Catalog (`gradle/libs.versions.toml`) |
| UI framework | Jetpack Compose (`androidx.tv:tv-material` + `LazyRow`/`LazyColumn` on TV; Material 3 on Mobile; `UniversalControls` for shared overlays) |
| Video playback | AndroidX Media3 ExoPlayer (`exoplayer`, `exoplayer-hls`, `exoplayer-dash`, `ui`) |
| Website rendering | Android WebView (single active instance, strict teardown) |
| Networking | AndroidX Media3 HTTP / optional singleton OkHttp only when Native Mode adapters require it |
| Local database | Room (with versioned migrations — no destructive resets) |
| Preferences | DataStore Preferences |
| Image loading | Coil (RAM-tier bounded cache: 6 MB Low-RAM / 12 MB Standard) |
| Background tasks | Kotlin Coroutines & Flow *(no WorkManager — avoids background DB/scheduler RAM overhead on 2 GB TVs)* |
| Debugging | Android Logcat & ADB Wi-Fi (`dumpsys meminfo`) |
| Testing | JVM unit tests, Android Lint, Emulator & physical Hisense TV |

Ensure dependency and Android version compatibility with API 28 (Android 9).
Evolve incrementally on top of the existing working universal APK codebase (`v0.7.1`+) rather than restarting from scratch.

---

## 3. Application Architecture

Develop StreamFlow using a modular architecture.

### Main components

1. Application Core
   - Navigation management.
   - User preferences.
   - Watch history.
   - Source management.
   - Error handling.

2. Native UI Engine
   - Home screen.
   - Movie catalogue.
   - Series catalogue.
   - Search.
   - Content details.
   - Watchlist.
   - Settings.

3. Website Integration Engine
   - Website adapters.
   - API integrations.
   - Permitted content parsing.
   - Content normalization.
   - Playback source resolution.
   - WebView fallback.

4. Playback Manager
   - Source validation.
   - Playback initialization.
   - Video format detection.
   - Quality selection.
   - Audio track detection.
   - Subtitle detection.
   - Playback error handling.

5. Native Video Player
   - Media3 ExoPlayer.
   - Custom TV playback interface.
   - Hardware decoding where supported.
   - Adaptive streaming.
   - Audio and subtitle controls.

---

## 4. Phase 1 – Project Foundation

Objective: Establish a working Android TV application.

Tasks:

1. Initialize the Kotlin Android project.
2. Configure Gradle and Android SDK.
3. Configure minimum Android version to API 28, subject to dependency compatibility.
4. Configure Android TV launcher support.
5. Establish modular application architecture.
6. Implement MainActivity.
7. Configure application theme.
8. Implement D-pad and remote navigation foundations.
9. Configure logging and error handling.
10. Create development and production build configurations.

Deliverables:

- Application launches successfully.
- Basic home screen is visible.
- Android TV remote navigation works.
- Application builds and runs on PC emulator.
- No unnecessary startup dependencies.

---

## 5. Phase 2 – Native Android TV Interface

Objective: Build the complete StreamFlow interface using native Android components.

Required screens:

1. Home
2. Discover
3. Movies
4. TV Shows
5. Search
6. Content Details
7. Watchlist
8. Continue Watching
9. Watch History
10. Sources
11. Settings

### UI Requirements

- Dark cinematic theme.
- TV-friendly horizontal poster carousels.
- D-pad navigation.
- Clear focus indicators.
- Lightweight animations.
- Lazy loading of posters.
- Image caching.
- Loading placeholders.
- Responsive layouts.
- Proper back-button handling.
- No unnecessary background rendering.

The main application UI must not depend on WebView.

---

## 6. Phase 3 – Website Integration Engine

Objective: Allow multiple supported websites to provide content through one unified native interface.

### Website Integration Architecture

Each website should have its own independent adapter.

Suggested structure:

integrations/
- core/
  - WebsiteAdapter.kt
  - ContentProvider.kt
  - PlaybackResolver.kt
  - SourceCapabilities.kt
- providers/
  - ProviderOne/
  - ProviderTwo/
  - ProviderThree/
- webview/
  - WebViewManager.kt
  - WebViewFallback.kt

### Standard Provider Functions

Each website adapter should implement supported operations:

- initialize()
- search()
- getMovies()
- getSeries()
- getDetails()
- getEpisodes()
- resolvePlayback()

Unsupported operations must be handled gracefully.

### Website Integration Methods

Support:

1. **Native Mode (`ContentSourceAdapter`)**: Official APIs, documented/public open feeds, personal media servers (e.g., Jellyfin/Plex), and user-supplied M3U/IPTV/JSON feeds.
2. **Lite Web Mode**: Optimized WebView with low-RAM GPU CSS saver, ad/tracker blocking, smart D-pad + on-demand Pointer Mode, and one-tap Native ExoPlayer handoff.
3. **Original Web Mode**: Unmodified WebView experience for websites that require their full original styling/animations.

Never scrape, bypass Cloudflare/DRM, or violate third-party website access restrictions.

### Content Normalization

Convert content from different websites into a common StreamFlow model.

Example:

data class StreamContent(
    val id: String,
    val title: String,
    val posterUrl: String?,
    val description: String?,
    val contentType: ContentType,
    val sourceId: String
)

All supported website content should use the same native UI components.

---

## 7. Phase 4 – Native Video Playback Engine

Objective: Build one unified native video player using AndroidX Media3 ExoPlayer.

### Supported Playback Formats

- MP4.
- HLS (.m3u8).
- MPEG-DASH (.mpd).
- Supported audio and subtitle formats.

### Video Quality Management

Implement:

- Auto quality selection.
- 360p.
- 480p.
- 720p.
- 1080p.
- 1440p where supported.
- 2160p where supported.

Display only actual available video representations.

### Audio Management

Implement:

- Audio language selection.
- Multiple audio track selection.
- Audio format information.
- Stereo and surround sound where supported.
- Audio delay adjustment.

### Subtitle Management

Implement:

- Embedded subtitles.
- External SRT subtitles.
- WebVTT and other supported formats.
- Subtitle language selection.
- Subtitle font size.
- Subtitle color.
- Background opacity.
- Subtitle positioning.
- Subtitle synchronization.

### Playback Controls

Core (Immediate):

- Play/Pause.
- Interactive seek scrubber + Seek forward/backward (-30s / -10s / +10s / +30s).
- Playback speed (0.5x–2x).
- Automatic Resume playback position & Continue Watching.
- Aspect ratio adjustment (Fit / Zoom / Stretch).
- Default video quality cap & manual quality selection.
- Preferred audio language & audio track selection.
- Preferred subtitle language & subtitle appearance styling (size, color, background opacity).

Stretch Goals (Phase 2 — external SRT/VTT only):

- Next episode auto-advance (for Native Mode series).
- Audio delay & external subtitle sync offset.

### Important Capability Rules

StreamFlow must distinguish between:

A. Source Capabilities:
- Actual video qualities.
- Available audio tracks.
- Available subtitle tracks.
- Supported streaming formats.
- DRM requirements.

B. StreamFlow Enhancements:
- Playback speed.
- Subtitle appearance.
- Audio delay.
- Subtitle synchronization.
- Aspect ratio.
- Custom seeking controls.

Never advertise unavailable source qualities, audio languages or subtitles.

StreamFlow can add player controls independently, but cannot manufacture missing source content or tracks.

---

## 8. Phase 5 – WebView Optimization and Fallback

Objective: Support websites that cannot be integrated into the native catalogue.

Implement:

- WebView-based website rendering.
- JavaScript support when required.
- Hardware acceleration where beneficial.
- Website-specific configuration.
- Cache management.
- Cookie/session management.
- D-pad navigation.
- Memory-aware lifecycle management.
- Error handling.
- WebView resource cleanup.

### Three Website Modes

1. Native Mode:
   Display supported website content through StreamFlow's native interface.

2. Lite Web Mode:
   Display the original website with suitable performance optimizations.

3. Original Web Mode:
   Display the website's original interface.

### Memory Management

- Avoid multiple simultaneously active WebViews.
- Release unused WebView instances.
- Avoid unnecessary background tasks.
- Release unused image resources.
- Stop unnecessary work when playback starts.
- Keep required playback resources active.

---

## 9. Phase 6 – Smart Playback Manager

Objective: Automatically initialize the most appropriate playback method.

Workflow:

1. User selects content.
2. Identify the content source.
3. Resolve an authorized playback source.
4. Validate the playback URL.
5. Detect media format.
6. Retrieve available quality representations.
7. Detect audio and subtitle tracks.
8. Check device compatibility.
9. Initialize ExoPlayer.
10. Handle playback errors and supported fallbacks.

Do not bypass DRM, authentication or website restrictions.

---

## 10. Phase 7 – User Library and Preferences

Implement:

- Continue Watching.
- Watch History.
- Watchlist.
- Favorites.
- Recently Added.
- Search History.
- Preferred Audio Language.
- Preferred Subtitle Language.
- Default Video Quality.
- Last Playback Position.
- Per-source preferences.

Use Room for structured local data and DataStore for preferences.

---

## 11. Phase 8 – Performance Optimization

Objective: Optimize the application for a 2 GB RAM Android TV.

### Performance Requirements

- Smooth D-pad navigation.
- Target 60 FPS UI rendering where supported.
- Minimize application startup time.
- Efficient image loading.
- Low unnecessary CPU consumption.
- Efficient memory utilization.
- Minimize video playback stuttering.
- Avoid memory leaks.
- Stable long-duration playback.

### Optimization Techniques

1. Lazy-load movie posters.
2. Implement image caching.
3. Use pagination.
4. Avoid unnecessary animations.
5. Limit concurrent network requests.
6. Release unused WebViews.
7. Manage ExoPlayer lifecycle correctly.
8. Avoid loading entire catalogues simultaneously.
9. Monitor CPU, RAM and GPU.
10. Test long playback sessions.

Measure performance on the actual target TV rather than assuming emulator results represent physical hardware performance.

---

## 12. Phase 9 – Testing and Deployment

### PC Emulator Testing

Test:

- Application launch.
- UI navigation.
- D-pad support.
- Movie catalogue.
- Search.
- Website integrations.
- Video playback.
- Quality switching.
- Audio track selection.
- Subtitle selection.
- Playback resume.
- Error recovery.

### Physical Hisense TV Testing

Test:

- Installation.
- Remote navigation.
- Application startup.
- Memory utilization.
- Video decoding.
- Audio output.
- Subtitle rendering.
- Buffering.
- Long-duration playback.
- Background/foreground transitions.
- Stability.

### Release

- Generate signed APK.
- Verify installation.
- Test application permissions.
- Verify Android TV launcher visibility.
- Perform final playback and performance tests.

---

## 13. Final Project Folder Structure

StreamFlow/
- app/
  - MainActivity.kt
  - StreamFlowApplication.kt
  - navigation/
- core/
  - common/
  - network/
  - database/
  - preferences/
  - models/
- ui/
  - home/
  - discover/
  - movies/
  - series/
  - search/
  - details/
  - library/
  - settings/
  - components/
- integrations/
  - api/
  - adapters/
  - parsers/
  - providers/
  - webview/
- playback/
  - engine/
  - manager/
  - quality/
  - audio/
  - subtitles/
  - controls/
- data/
  - repositories/
  - sources/
- testing/
  - unit/
  - integration/
  - performance/

---

## 14. Development Milestones (Living Status)

- **M1: Android Project Foundation** — **Complete** (Single Universal TV + Mobile APK, AMOLED Black default theme, Room + DataStore)
- **M2: Native Android TV & Mobile Interface** — **Complete** (`v0.10.0`: Home, Continue Watching, Discover with TMDB Trending/Movies/TV Shows/Search + Open Cinema + M3U playlists, Content Details with HD backdrops & trailers, Watchlist, Favorites, History, Settings)
- **M3: Native Media3 ExoPlayer** — **Complete** (`SurfaceView` hardware decoding, live Cookie/Referer/Origin header forwarding, hold-to-seek, hidden-bar seeking, interactive scrubber)
- **M4: Website & Content Source Integration Framework** — **Complete** (`ContentSourceAdapter`, `OpenCatalogSourceAdapter`, `M3uPlaylistParser`, `TmdbCatalogClient` with user-local DataStore API key)
- **M5: First Native Content Integrations** — **Complete** (TMDB v3 metadata + Open Cinema + user-supplied M3U/IPTV playlists)
- **M6: Audio, Video Quality and Subtitle Management** — **Complete** (`master.m3u8` priority preservation, sidecar `.vtt`/`.srt`/DOM `<track>` capture, `CaptionStyleCompat` styling, Default Quality / Preferred Audio & Subtitle languages, Speed 0.5x–2x, Aspect Ratio)
- **M7: WebView Fallback and Optimization** — **Complete** (`Lite Web` / `Original Web` / `Native` modes, ad/tracker & webfont/GIF bloat blocking, Auto-Open Native ExoPlayer, Smart D-pad + On-Demand Pointer Mode)
- **M8: Watchlist, History and Preferences** — **Complete** (Room migrations `1 -> 4`, Continue Watching auto-resume, Watchlist, Watch History)
- **M9: Performance Optimization** — **Complete** (2 GB RAM `DevicePerformanceProfile`, Coil 6 MB `RGB_565`, zero-recomposition idle playback, `View.GONE` WebView during ExoPlayer)
- **M10: Physical Hisense TV Validation & `v1.0.0` Release** — **Ready for final hardware verification**

### Recommended Implementation Order

Develop the native UI and native player independently before starting complex website integrations.

This ensures that the application architecture and playback system are stable before connecting multiple external content sources.

---

## 15. Final Product Vision

StreamFlow should become a lightweight, native Android TV streaming application with:

- One unified native interface for multiple supported websites.
- A powerful native video player.
- Consistent video, audio and subtitle controls.
- Website-specific content integrations.
- Optimized WebView fallback.
- Low memory consumption.
- Excellent Android TV remote navigation.
- Watchlist and playback history.
- Easy addition of new website integrations.
- Reliable performance on lower-end Android TVs.

### Non-Negotiable Development Principles

1. Native-first architecture.
2. One unified playback engine.
3. Modular website integrations.
4. Actual source capability detection.
5. No fake quality or subtitle options.
6. No unnecessary background WebViews.
7. Proper memory and resource management.
8. Respect website access and DRM restrictions.
9. Test on the actual Hisense TV.
10. Maintainable, reusable and well-documented code.

**Final Goal:** StreamFlow should not simply be a browser containing multiple streaming websites. It should be a native Android TV application that provides its own interface, playback experience and content management while integrating supported external sources.