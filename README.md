# Pixel Audio DSP Controller

A clean, lightweight, 100% local Android system-wide sound mixer and DSP controller built in Kotlin + Jetpack Compose (Material 3) for Google Pixel phones (`minSdk = 33`, `compileSdk = 36`, `targetSdk = 36`, running on Pixel 10 Pro / Pixel 11 on Android 17).

## Tech Stack & Dependencies

Pinned in [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and [`app/build.gradle.kts`](app/build.gradle.kts):

- **Toolchain**: JDK 17 (`org.gradle.java.home`), Gradle `8.11.1`, Android Gradle Plugin `8.9.1`, Kotlin `2.1.0`
- **UI**: Jetpack Compose BOM `2025.12.00`, Material 3 (Dynamic Color), Material Icons Extended
- **AndroidX & Lifecycle**: `core-ktx` `1.15.0`, `activity-compose` `1.10.0`, `lifecycle-*` `2.8.7` (`runtime-ktx`, `runtime-compose`, `viewmodel-compose`, `lifecycle-service`)
- **Persistence & Async**: Jetpack `datastore-preferences` `1.1.2`, `kotlinx-serialization-json` `1.7.3`, `kotlinx-coroutines-android` `1.9.0`

## Project Structure

```text
pixel-audio-dsp/
├── .gitignore
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/...
        └── java/com/pixeldsp/audio/
            ├── MainActivity.kt
            ├── PixelDspApplication.kt
            ├── data/DspRepository.kt
            ├── device/
            │   ├── AudioDeviceMonitor.kt
            │   ├── BluetoothCodecMonitor.kt
            │   ├── SpatialAudioMonitor.kt
            │   └── UsbDacMixerManager.kt
            ├── engine/
            │   ├── AudioDspService.kt
            │   ├── DspServiceBridge.kt
            │   └── DynamicsProcessingEngine.kt
            ├── model/
            │   ├── BuiltInPresets.kt
            │   └── DspModels.kt
            └── ui/
                ├── MainViewModel.kt
                ├── PixelDspApp.kt
                ├── screens/
                │   ├── AdvancedPixelScreen.kt
                │   └── MixerScreen.kt
                └── theme/Theme.kt
```

## Android 17 / Pixel API Edge Cases

1. **Session Mode vs. Global Mix (`session 0`)**:
   - **Session Mode (Default)** listens for `AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` / `CLOSE` broadcasts and attaches `DynamicsProcessing` directly to each active media session. This is the cleanest, officially supported path on Android 17.
   - **Global Mix (`session 0`)** is deprecated in `DynamicsProcessing.java` and may be rejected or bypassed by OEM/Pixel audio policies on certain output routes (e.g., Spatializer-active or direct/offload paths). The engine catches any attachment exception and surfaces it in the UI without crashing.
2. **Targeting API 36 (`compileSdk = 36`, `targetSdk = 36`)**:
   - All audio APIs used (`DynamicsProcessing`, `Spatializer`, `setPreferredMixerAttributes`, and Bluetooth codec telemetry) are available in API 36 and run natively on Android 17 while avoiding `targetSdk = 37` background audio restrictions and AGP `9.1.0+` / Compose `1.13+` AAR metadata requirements.
3. **USB-C DAC Bit-Perfect Mode (`MIXER_BEHAVIOR_BIT_PERFECT`)**:
   - Available on Android 14+ (API 34+) via `AudioManager.getSupportedMixerAttributes()` and `setPreferredMixerAttributes()`.
   - When `MIXER_BEHAVIOR_BIT_PERFECT` is selected for a compatible USB-C DAC, Android bypasses the software audio mixer and `DynamicsProcessing` pipeline to deliver unmodified PCM frames to the DAC.
4. **Bluetooth Codec Monitoring (including Android 17 LHDC v5 & LE Audio LC3)**:
   - LE Audio (`TYPE_BLE_HEADSET`) is detected via public `AudioDeviceInfo` APIs.
   - A2DP codec details (`BluetoothA2dp.getCodecStatus`, `getExtendedCodecType`, `CODEC_ID_LHDCV5`) are `@hide` system APIs; `BluetoothCodecMonitor` uses guarded reflection and falls back cleanly with quick-launch buttons to Bluetooth Settings and Developer Options if restricted.
5. **Optional ADB Commands for Sideloading & Power-User Reliability**:
   - Grant unrestricted battery usage so Doze never throttles the foreground service:
     ```bash
     adb shell dumpsys deviceidle whitelist +com.pixeldsp.audio
     ```
   - Allow hidden-API reflection for live A2DP codec readout (if restricted by policy):
     ```bash
     adb shell settings put global hidden_api_policy 1
     ```

## Build & Deployment Nuances (Crostini Linux / ChromeOS & Android 17)

Getting `pixel-audio-dsp` from an initial scaffold to a running APK on a Pixel in Crostini Linux required resolving several environment, tooling, and API quirks:

### 1. JDK 17 Path Propagation in Crostini & Antigravity
- **Nuance:** Crostini Linux had no JDK preinstalled, and GUI apps launched from the ChromeOS shelf (such as Antigravity IDE) do not always inherit `~/.bashrc` exports immediately.
- **Fix:** Installed `openjdk-17-jdk` via `apt` (`/usr/lib/jvm/java-17-openjdk-amd64`), exported `JAVA_HOME`, and pinned `org.gradle.java.home=/usr/lib/jvm/java-17-openjdk-amd64` in `gradle.properties` so Gradle resolves JDK 17 regardless of shell session state.

### 2. Gradle Wrapper (`gradlew`) & AGP 8.9.1 Version Gate
- **Nuance:** Debian's `apt` Gradle package is too old for Kotlin DSL (`.kts`) scripts, and AGP `8.9.1` enforces a minimum Gradle version of `8.11.1` before executing any tasks.
- **Fix:** Generated the Gradle wrapper directly at `8.11.1` (`gradle-8.11.1-bin.zip`) and marked `gradlew` executable (`chmod +x gradlew`).

### 3. Headless Android SDK Layout, API 36 Alignment & `android-37.0` Naming
- **Nuance:** Without Android Studio installed, `sdkmanager` requires the nested `~/Android/Sdk/cmdline-tools/latest` directory layout. Additionally, AGP `8.9.1` expects `platforms;android-37` whereas Android 17 SDK packages use `platforms;android-37.0`, and `compose-bom:2026.12.00` requires `compileSdk = 37` + AGP `9.1.0+`.
- **Fix:** Installed standalone command-line tools and `platform-tools`, accepted licenses via CLI, pointed `local.properties` (`sdk.dir`) to `~/Android/Sdk`, set `compileSdk = 36` / `targetSdk = 36` in `app/build.gradle.kts`, and pinned `composeBom = "2025.12.00"` in `gradle/libs.versions.toml`. (If you later target API 37 with AGP 9.1+, symlink `android-37.0` to `android-37` if needed.)

### 4. Kotlin & Android Audio SDK Constant Fixes
- **Nuance:** Two API constant issues surfaced during `:app:compileDebugKotlin`:
  - `SpatialAudioMonitor.kt` referenced an internal AOSP HAL constant (`SPATIALIZER_IMMERSIVE_LEVEL_MCHAN_BED_PLUS_OBJECTS`) instead of a public SDK constant.
  - `DynamicsProcessingEngine.kt` referenced `VARIANT_FAVOR_FREQUENCY_RESOLUTION` inside `DynamicsProcessing.Config.Builder(...)` without qualifying the outer `DynamicsProcessing` class.
- **Fix:** Updated `SpatialAudioMonitor.kt` to use `Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_OTHER` / `SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL`, and qualified `DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION` in `DynamicsProcessingEngine.kt`.

### 5. Concurrent Daemon Collisions (`D8` / `mergeProjectDexDebug`)
- **Nuance:** Running a terminal Gradle build while an IDE Gradle server/daemon is active can cause `D8: Invalid output ... /mergeProjectDexDebug/` or `NoSuchFileException` errors.
- **Fix:** Stop background daemons and run a clean single-use build:
  ```bash
  ./gradlew --stop && ./gradlew clean assembleDebug --no-daemon --max-workers=2
  ```

### 6. ChromeOS USB Isolation & the ADB RSA Handshake
- **Nuance:** ChromeOS holds onto USB connections by default rather than exposing them to the `penguin` Linux container (`no devices/emulators found`), and requires the Pixel to be switched from **Charging only** to **File Transfer** before ChromeOS offers Linux USB passthrough. Once passed through, ADB initially reported `device unauthorized` until the Pixel accepted the container's newly generated RSA key.
- **Fix:** Enabled USB passthrough in ChromeOS Linux settings (or used Wireless Debugging over Wi-Fi), revoked stale USB debugging authorizations on the Pixel, restarted the ADB server (`adb kill-server && adb start-server`) to trigger the RSA prompt, and deployed via `adb install -r`.

## Building & Sideloading (Chromebook Plus / Crostini Linux)

### 1. Build Environment Prerequisites

1. **JDK 17:** Install OpenJDK 17 (`sudo apt install -y openjdk-17-jdk`) and pin it in `gradle.properties`:
   ```properties
   org.gradle.java.home=/usr/lib/jvm/java-17-openjdk-amd64
   ```
2. **Android SDK:** Install Android Command-Line Tools (`~/Android/Sdk/cmdline-tools/latest`) and `platform-tools`, accept licenses, and point `local.properties` to it (ignored by `.gitignore`):
   ```properties
   sdk.dir=/home/<your-username>/Android/Sdk
   ```
3. **Compile the Debug APK:**
   ```bash
   cd pixel-audio-dsp
   ./gradlew assembleDebug --no-daemon --max-workers=2
   ```
   The compiled APK outputs to `app/build/outputs/apk/debug/app-debug.apk`.

### 2. Prepare Your Pixel Phone

1. Open **Settings > About phone** and tap **Build number** 7 times to unlock Developer Options.
2. Open **Settings > System > Developer options** and enable **USB debugging** (and/or **Wireless debugging**).

### 3. Option A: Sideload via USB-C Cable (ChromeOS Linux Passthrough)

1. Plug your Pixel into your Chromebook using a data-capable USB-C cable.
2. Swipe down the notification shade on your Pixel, tap **Charging this device via USB**, and select **File Transfer / Android Auto**.
3. Open **ChromeOS Settings > About ChromeOS > Developers > Linux development environment > Manage USB devices** and toggle your Pixel **ON**.
4. Unlock your Pixel and tap **Allow** (check _Always allow from this computer_) on the **Allow USB debugging?** prompt.
   - _Troubleshooting:_ If `adb devices` reports `unauthorized`, go to **Developer options** on your Pixel, tap **Revoke USB debugging authorizations**, toggle **USB debugging** off and back on, and run `adb kill-server && adb start-server` in your Linux terminal.
5. Verify the connection and install the APK:
   ```bash
   adb devices
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

### 4. Option B: Sideload Over Wi-Fi via Wireless Debugging (No Cable)

1. Ensure both your Chromebook and Pixel are on the same Wi-Fi network.
2. On your Pixel, open **Settings > System > Developer options > Wireless debugging** and tap **Pair device with pairing code**.
3. In your Chromebook Linux terminal, pair using the **pairing port**, connect using the **main port** shown on the Wireless debugging screen, and install:
   ```bash
   adb pair <IP>:<PAIRING_PORT>
   adb connect <IP>:<MAIN_PORT>
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

### 5. Option C: Share & Install on Family Pixels (No ADB Required)

1. In the ChromeOS **Files** app, right-click **Downloads** and select **Share with Linux** (if not already shared).
2. Copy the APK to your ChromeOS Downloads folder:
   ```bash
   cp app/build/outputs/apk/debug/app-debug.apk /mnt/chromeos/MyFiles/Downloads/pixel-audio-dsp.apk
   ```
3. Send `pixel-audio-dsp.apk` to other Pixel phones via Quick Share, Messages, or Google Drive, tap the file on the receiving phone, and approve **Install unknown apps** when prompted.
