# StreamFlow — Architecture

## 1. High-Level Architecture

StreamFlow uses a single `:app` Gradle module with clean package boundaries, MVVM (`ViewModel` + `StateFlow`), and lightweight manual DI (`AppContainer` in `StreamFlowApp`).

```
MainActivity (single universal entry point)
  ├── Runtime DeviceFormFactor detection (TV vs. MOBILE)
  ├── Dedicated native FrameLayout slot for WebView fullscreen video (Phase 4)
  └── Compose Root
        ├── DeviceFormFactor.TV     --> ui/tv/TvAppRoot (androidx.tv:tv-material + LazyRow/LazyColumn)
        └── DeviceFormFactor.MOBILE --> ui/mobile/MobileAppRoot (Material 3)
              │
              ▼ (100% shared)
        feature/ (ViewModels & UI State)
              │
              ▼
        data/ (Repositories, Room DAOs, DataStore)  &  browser/ (BrowserEngine, WebViewEngine)
```

## 2. Single Universal APK Strategy

- **`AndroidManifest.xml`**:
  - `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />`
  - `<uses-feature android:name="android.software.leanback" android:required="false" />`
  - `MainActivity` registers both `CATEGORY_LAUNCHER` (smartphones) and `CATEGORY_LEANBACK_LAUNCHER` (Android TV), with `android:icon` and a `320x180` `android:banner`.
  - `android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|smallestScreenSize"` prevents `MainActivity` recreation from destroying an active `WebView` during fullscreen/orientation transitions.
- **`DeviceFormFactor`**:
  - Evaluated once in `MainActivity` using `UiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION || packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)`.
  - Provided to Compose via `LocalDeviceFormFactor`. Only the active form factor's composables are ever composed, keeping TV RAM usage minimal.

## 3. Browser Core Architecture (Phase 4)

- **`BrowserEngine` interface**: Minimal engine abstraction (`loadUrl`, `goBack`, `goForward`, `reload`, `destroy`, `state: StateFlow<BrowserState>`) so alternative engines (e.g., GeckoView) could be evaluated later without overengineering.
- **`WebViewEngine`**:
  - **One active instance**: Scoped to `BrowserScreen`/`BrowserSession` (never held in a `ViewModel`). Fully destroyed (`loadUrl("about:blank")`, `stopLoading()`, `removeAllViews()`, `destroy()`) when returning to Home.
  - **Hardware-accelerated HTML5 playback**: Relies on the website's own `<video>` player and Android `MediaCodec` hardware decoders.
  - **Fullscreen video**: `WebChromeClient.onShowCustomView` attaches the video view into `MainActivity`'s native fullscreen `FrameLayout`, hides system bars, and intercepts Back to call `onCustomViewHidden()`.
  - **Cursor-free TV Spatial Navigation**: Injects a lightweight JS spatial navigator with a `MutationObserver` (essential for SvelteKit/React SPAs like `cinejoy.pk`) that highlights the nearest focusable card/link/button with a TV focus ring on D-pad input — no mouse cursor rendered.
  - **Media keys**: Forwards `KEYCODE_MEDIA_PLAY_PAUSE`, `KEYCODE_MEDIA_FAST_FORWARD`, and `KEYCODE_MEDIA_REWIND` to the active WebView.
  - **Hardening**: Implements `onRenderProcessGone` crash recovery UI, blocks `window.open`/`target="_blank"` pop-ups and `intent://` redirects, restricts navigation to `http://` and `https://`, grants `RESOURCE_PROTECTED_MEDIA_ID` only on HTTPS origins, and defaults to Desktop User-Agent on TV / Mobile User-Agent on smartphones.
  - **SPA history tracking**: Uses both `onPageFinished` and `doUpdateVisitedHistory` so client-side SPA route transitions update navigation state and browsing history.

## 4. Memory & Performance Discipline (Hisense A71F — 2 GB RAM)

- Single active WebView, zero background tabs, zero preloading.
- Full WebView destruction on exit to Home; `onPause()`/`onResume()` lifecycle forwarding.
- `ComponentCallbacks2.onTrimMemory` trims Coil image cache (bounded to ~10–15 MB) and non-essential caches under memory pressure.
- No backdrop blurs or heavy shadows on Mali-470 MP GPU.
