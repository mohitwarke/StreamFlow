# StreamFlow Performance & Hardware Validation Checklist

Primary target: **Hisense A71F** — Android 9 (API 28), 2 GB RAM, 1080p 60 Hz panel (Mali-470 GPU).

Always benchmark the **release APK** (debug Compose builds are significantly slower).

## 1. Build & install

```powershell
# Local release signing (never commit these files):
#   keystore.properties (git-ignored) OR environment variables:
#   STREAMFLOW_KEYSTORE_FILE, STREAMFLOW_KEYSTORE_PASSWORD,
#   STREAMFLOW_KEY_ALIAS, STREAMFLOW_KEY_PASSWORD
.\gradlew.bat assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

`assembleRelease` now fails if no stable release signing key is configured — it never falls back to the debug keystore.

## 2. Automated frame / memory snapshot

```powershell
# Quick automated pass (interactive flag lets you perform the exact gesture):
.\scripts\perf-check.ps1 -Scenario coldstart
.\scripts\perf-check.ps1 -Scenario all -Interactive

# Raw adb equivalents:
adb shell dumpsys gfxinfo com.streamflow.app reset
# ...perform interaction on device...
adb shell dumpsys gfxinfo com.streamflow.app
adb shell dumpsys meminfo com.streamflow.app
adb shell am force-stop com.streamflow.app
adb shell am start -W -n com.streamflow.app/.MainActivity
```

### Acceptance targets

| Area | Target |
| --- | --- |
| Transition / navigation frames | ≥ 90% frames ≤ 16.6 ms; no sustained frame > 33 ms |
| Janky frames | Minimise; compare each change against the saved baseline |
| Cold start (`TotalTime`) | Record baseline and flag regressions > 200 ms |
| Memory (Total PSS) | Stable during a 5-minute browsing session; no continuous growth |
| Image memory | Check after poster rail scroll; low-RAM Coil cache = 20 MB mem / 64 MB disk |

## 3. Functional checks (TV)

- [ ] D-pad navigation across Discover rails, poster focus scale, filter pills.
- [ ] Left sidebar: initial hint visible once, expands on focus, tab switching.
- [ ] Category open → Back returns to saved scroll position and restores focus to the genre card.
- [ ] Details: hero image sharpness (ARGB_8888, `w1280` backdrop), episode stills (`w780`), Sources drawer open/close, Back returns to the exact card.
- [ ] Settings → **Screen transitions** On/Off feels different and persists after restart.
- [ ] Settings → **Backup & restore** export/import round-trip.
- [ ] Remote media keys control playback in native player and WebView.
- [ ] VidNest embed and SuperEmbed fallback open correctly in WebView.
- [ ] Auto-update: notification when backgrounded, popup on foreground, download + SHA-256 verification + install.
- [ ] Background update UX: Download → **Hide** continues downloading; completion prompts **Install APK** / **Later**; **Later** keeps the verified APK ready with dots on Settings + Check for Update (and mobile ready notification); Check for Updates reopens the ready state; D-pad focus stays on the active primary action across state changes.
- [ ] Up Next card shows the next episode after finishing an episode.
- [ ] Backup export/import round-trip (no secrets/tokens in JSON); local subtitle import; Trakt connect/disconnect; Android TV Watch Next row.
- [ ] Screen transitions On/Off persists and respects system animator scale 0.

## 4. Signing & update continuity

- Every release APK must be signed by the same keystore as `v0.16.8` (stored in CI secrets, never rotated casually) so existing installs can update in place.
- `v0.17.0` was re-released with that same legacy signing key after replacing the initial mismatched-key build that caused the "package conflicts with an existing package" update error.
- The release workflow verifies `versionName` matches the pushed `v*` tag before publishing.
- Releases publish `StreamFlow-vX.Y.Z.apk` and `StreamFlow-vX.Y.Z.apk.sha256`.
