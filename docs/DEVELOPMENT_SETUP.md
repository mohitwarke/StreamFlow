# StreamFlow — Windows & VS Code Development Setup

## 1. Current Environment Readiness Report

Inspected on this Windows machine:

| Tool | Status | Action Needed |
|---|---|---|
| Java / JDK 17 | **Not installed** (`JAVA_HOME` unset, `java` not on `PATH`) | Install Eclipse Temurin JDK 17 (`winget` or installer) |
| Android SDK | **Not installed** (`ANDROID_HOME` unset, no SDK folder found) | Install Android Studio OR Android SDK Command-Line Tools |
| Gradle | **Not installed globally** | Use project Gradle Wrapper (`.\gradlew.bat`) once JDK 17 is installed |
| `winget` | **Available** | Can be used for quick JDK 17 / Android Studio installation |
| Android Emulators (AVDs) | **None configured** | Create Android TV (API 28 or 33) + Phone AVDs after SDK setup |

## 2. Required Tool Installation (Windows)

### Step A: Install JDK 17 (Required by AGP 8.7 & Gradle 8.9)

> **Note:** **Java 8 will NOT work.** Android Gradle Plugin 8.7.3 strictly requires **JDK 17** (minimum) on the build machine. The compiled APK still runs on Android 9 (API 28). If you need Java 8 for other projects, install JDK 17 side-by-side and set `org.gradle.java.home=<path-to-jdk-17>` in `gradle.properties`.

```powershell
winget install --id EclipseAdoptium.Temurin.17.JDK -e
```

Then set `JAVA_HOME` (e.g., `C:\Program Files\Eclipse Adoptium\jdk-17...`) and add `%JAVA_HOME%\bin` to `PATH`.

### Step B: Install Android SDK + Emulators

**Recommended (easiest for emulators & SDK management):**
```powershell
winget install --id Google.AndroidStudio -e
```
Launch Android Studio once to install the Android SDK into `%LOCALAPPDATA%\Android\Sdk` (with **Android 15 / API 35** platform, **Build-Tools 35.0.0**, **Platform-Tools**, and **Android Emulator**).

Set environment variables:
- `ANDROID_HOME = %LOCALAPPDATA%\Android\Sdk`
- Add `%ANDROID_HOME%\platform-tools` and `%ANDROID_HOME%\emulator` to `PATH`.

Then create `local.properties` in `D:\StreamFlow\local.properties` (git-ignored):
```properties
sdk.dir=C\:\\Users\\<your-username>\\AppData\\Local\\Android\\Sdk
```

### Step C: Create Android TV & Phone Emulators

Using Android Studio Device Manager (or `avdmanager`):
1. **Android TV Emulator**: Television (1080p), Android 9 (API 28) or Android 13 TV system image, 2 GB RAM (to mirror Hisense A71F).
2. **Smartphone Emulator**: Pixel 6 / Medium Phone, Android 13+ system image.

## 3. Recommended VS Code Extensions

- **Kotlin** (`fwcd.kotlin` or JetBrains Kotlin language support)
- **Gradle for Java** (`vscjava.vscode-gradle`)
- **Android iOS Emulator** (optional, for launching AVDs from VS Code)

## 4. First-Time Bootstrap & Build Commands on a New Machine (PowerShell)

`gradle/wrapper/gradle-wrapper.properties` is already configured for **Gradle 8.9**, but `gradlew`, `gradlew.bat`, and `gradle-wrapper.jar` were not generated on the initial machine (no JDK/Gradle installed). On your new machine:

```powershell
# 1. Generate Gradle wrapper scripts (or simply open D:\StreamFlow once in Android Studio)
gradle wrapper --gradle-version 8.9

# 2. Build universal debug APK (TV + Smartphone)
.\gradlew.bat assembleDebug

# 3. Install onto running emulator or connected Hisense A71F
adb install -r .\app\build\outputs\apk\debug\app-debug.apk

# 4. Launch on Android TV
adb shell monkey -p com.streamflow.app -c android.intent.category.LEANBACK_LAUNCHER 1
```
