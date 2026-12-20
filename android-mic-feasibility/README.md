# AI Always Listening – Android Microphone Feasibility Test (Phase 1)

A small native Android app (Kotlin) that measures whether a future 24/7 AI
personal assistant can keep the microphone running on a **Samsung Galaxy S25
Ultra**. It only tests the microphone. It is **not** the assistant.

- Records only after you press **Start Test**, always with a visible notification and a **STOP** button.
- Saves audio and logs **on the phone only**. No network permission, no uploads.
- Uses only public Android APIs. It does **not** bypass call-recording or privacy restrictions.

| Item | Location |
|---|---|
| Installable APK | `dist/MicFeasibilityTest-phase1-v1.0.apk` |
| Kotlin source | `app/src/main/java/com/amr/micfeasibility/` |
| Test checklist | `docs/TEST_CHECKLIST.md` |
| Technical report and GO / NO-GO | `docs/TECHNICAL_REPORT.md` |

APK SHA-256: `be1e7f1302b10d5e3bbe929c38be8923d8abf8090029ef1b5b50422015fc3eed`

## Build facts

| | |
|---|---|
| Package | `com.amr.micfeasibility`, version 1.0-phase1 (code 1) |
| compileSdk / targetSdk | 37 (Android 17) |
| minSdk | 31 (Android 12) |
| Toolchain | Android Gradle Plugin 9.5.3 (built-in Kotlin 2.2.10), Gradle 9.9.4, JDK 21, build-tools 37.0.0 |
| Signing | Test-only key `app/feasibility-test.keystore` (password `feasibility`). Committed on purpose so a rebuilt APK installs over the old one. Never use it for a production app. |
| Audio format | 16 kHz, mono, 16-bit PCM WAV, source `VOICE_RECOGNITION` (falls back to `MIC`), new file every 15 min and at every call start/end |
| Storage use | About 1.9 MB per minute, about 115 MB per hour |

## Installation on the S25 Ultra

### Option A – install from the phone (no PC)

1. Copy `MicFeasibilityTest-phase1-v1.0.apk` to the phone (USB, Google Drive or Quick Share).
2. Open it with **My Files**. When asked, allow **Install unknown apps** for My Files.
3. **Auto Blocker:** if One UI blocks the install, open **Settings → Security and privacy → Auto Blocker**, switch it off for the install, then switch it back on.
4. If Google Play Protect warns about an unknown developer, choose **More details → Install anyway**. The app is a self-signed test build.

### Option B – install with ADB (recommended: you also get live logs)

1. On the phone: **Settings → About phone → Software information**, tap **Build number** 7 times. Then **Settings → Developer options → USB debugging: ON**.
2. On the PC (Android platform-tools installed):
   ```
   adb devices
   adb install -r dist/MicFeasibilityTest-phase1-v1.0.apk
   adb logcat -s MicFeasibility
   ```

### First-run setup (do this before testing)

1. Open **Mic Feasibility Test** and press **Start Test**. Allow:
   - Microphone: **While using the app**
   - Phone: **Allow** (only reads call state: idle, ringing or in call; it never reads numbers)
   - Notifications: **Allow** (required: the app refuses to record without a visible notification)
2. Press **STOP**, then set up battery (required for the 60-minute and screen-locked tests):
   - Press **Allow running without battery optimization**, then confirm **Allow**.
   - Press **Open App info** → **Battery** → **Unrestricted**.
   - **Settings → Battery → Background usage limits**: make sure the app is **not** in *Sleeping apps* or *Deep sleeping apps*. Switch **Put unused apps to sleep** off for the test period.
   - Switch off **Power saving** during the tests.
3. Check that the **Battery optimization** row shows **Unrestricted (exempt)** in green.

### Getting the results off the phone

- **Export Diagnostic Report** writes a `.txt` report (device, OS build, permissions, per-scenario evidence, your verdicts, process exit reasons, file list, full event log) and opens the Android share sheet (Gmail, Drive, Quick Share…).
- The recordings are in app storage:
  `/sdcard/Android/data/com.amr.micfeasibility/files/recordings/`
  ```
  adb pull /sdcard/Android/data/com.amr.micfeasibility/files/recordings/ ./recordings
  adb pull /sdcard/Android/data/com.amr.micfeasibility/files/reports/ ./reports
  ```
  The Samsung **My Files** app may not open `Android/data`; use ADB or a PC over USB (MTP).
- Uninstalling the app **deletes all recordings**. Delete any call recordings once the test is finished.

## Rebuilding from source

```
# Requires JDK 17+ and the Android SDK with platform 37 and build-tools 37.0.0
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew testDebugUnitTest assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk
```

## Source layout

| File | Role |
|---|---|
| `RecorderService.kt` | Microphone foreground service: AudioRecord loop, WAV segments, wake lock, interruption detection and recovery, screen/call/audio-mode listeners, optional audio focus, live notification |
| `CallAudioProbe.kt` | During a call, asks Android (public API only) whether VOICE_CALL / VOICE_DOWNLINK / VOICE_UPLINK / VOICE_COMMUNICATION can be opened, and logs the answer |
| `MainActivity.kt` | Dark UI: mic status, duration, level meter, live status, battery, call test, scenarios and verdicts, export |
| `Scenarios.kt` | Automatic evidence for the 9 scenarios. It never marks PASS by itself |
| `ReportBuilder.kt` | Diagnostic report |
| `TestState.kt` / `EventLog.kt` | Persisted counters and the timestamped event log (survive kills and restarts) |
| `BootReceiver.kt` | After a restart during a test: posts a "tap to resume" notification. It never turns the microphone on by itself |
| `MicTestApp.kt` | Detects process deaths and reads Android's exit reason (Samsung kills, low memory, crash) |
| `WavWriter.kt` | Crash-safe WAV writer (header updated every 5 s) |
