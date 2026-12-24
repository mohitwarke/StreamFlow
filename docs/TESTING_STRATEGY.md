# StreamFlow — Testing Strategy

## 1. Testing Layers

1. **JVM Unit Tests (`app/src/test/`)**:
   - URL validation & sanitization (HTTP/HTTPS only, blocking `javascript:`, `file:`, `intent://`).
   - Repository logic, favorites toggling, history deduplication, and ViewModel state transitions.
2. **Emulator Testing (Primary Dev Loop)**:
   - **Android TV Emulator** (1080p, 2 GB RAM, API 28/33): Test D-pad-only navigation, focus restoration, collapsible toolbar, spatial navigation on websites, and fullscreen video.
   - **Smartphone Emulator**: Test runtime `DeviceFormFactor.MOBILE` adaptation, touch navigation, portrait/landscape rotation during playback.
3. **Final Hardware Validation — Hisense A71F (Android 9, API 28, 2 GB RAM, Mali-470 MP)**:
   - Sideload universal APK via `adb install -r` or USB.
   - Check installed **Android System WebView** version on the TV first (modern SvelteKit SPAs like `cinejoy.pk` require a reasonably current WebView for ES modules & smooth MediaCodec playback).

## 2. Website Compatibility Test Matrix (Phase 4–6)

Representative test target: `https://cinejoy.pk/` (verified SvelteKit SPA using ES modules, client-side routing, and Service Worker).

Verify for each tested site:
- Initial page load and SPA route transitions (`doUpdateVisitedHistory`)
- Cursor-free D-pad card-to-card navigation (visible focus ring, smooth scrolling)
- Search input & on-screen TV keyboard handling
- Movie playback startup, 720p/1080p smoothness, audio sync
- Native fullscreen takeover (`onShowCustomView`) and Back to exit fullscreen
- Pop-up / `intent://` redirect blocking
- Persistent cookies/sessions across restarts
- `onRenderProcessGone` recovery under heavy pages
- Clean WebView teardown when returning to Home

## 3. Hisense A71F Performance & Memory Metrics

Measure with `adb shell dumpsys meminfo com.streamflow.app` and `adb logcat`:
- Cold startup time to Home dashboard
- Idle RAM on Home (before opening Browser and after returning from Browser — verify WebView memory is released)
- Peak RAM during browsing & 30-minute video playback
- Frame responsiveness on Mali-470 MP during carousel scrolling
- APK size & usable storage impact on 8 GB free internal storage
