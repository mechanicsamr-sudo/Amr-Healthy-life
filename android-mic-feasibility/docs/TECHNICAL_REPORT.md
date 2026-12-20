# Technical Report – AI Always Listening, Android Microphone Feasibility (Phase 1)

| | |
|---|---|
| Target device | Samsung Galaxy S25 Ultra |
| Target OS | Android 17 (API 37), One UI: **record the actual version from the device** (checklist step 0) |
| App | Mic Feasibility Test 1.0-phase1, `com.amr.micfeasibility`, targetSdk 37 |
| Report status | **Pre-test.** Sections 1–4 are complete. Section 5 (device results) is empty until the tests run on the physical S25 Ultra. |
| Date | 2026-12-20 |

> **No scenario has been verified yet.** The APK was built and unit-tested in a Linux
> build container with no Android device and no emulator (the container has no
> hardware virtualization). No microphone behavior has been observed. Everything
> in sections 2 and 3 is an **expectation** based on Android platform rules; it
> must be confirmed or corrected with the device results in section 5.

---

## 1. What was built

A standalone Kotlin app that runs the microphone in an Android **foreground
service of type `microphone`**, records to local WAV files, and measures what
the OS really delivers in each scenario.

| Requirement | Implementation |
|---|---|
| Foreground service, microphone type | `RecorderService`, `android:foregroundServiceType="microphone"`, `ServiceCompat.startForeground(..., FOREGROUND_SERVICE_TYPE_MICROPHONE)`; started only from the visible activity |
| Permissions | `RECORD_AUDIO` (runtime), `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` (Android 14+), `POST_NOTIFICATIONS` (runtime, Android 13+), `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, optional `READ_PHONE_STATE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` |
| AudioRecord | 16 kHz mono PCM16, `VOICE_RECOGNITION` source (fallback `MIC`), 100 ms blocks, ≥ 1 s buffer |
| Persistent notification | Ongoing, shows duration and level, **STOP RECORDING** action; refreshed every 5 s. The app refuses to start if notifications are denied, so recording can never be hidden |
| Partial wake lock | Held only while recording (24 h safety timeout), released on stop |
| Interruptions | (a) `AudioRecordingCallback.isClientSilenced` (Android silenced our capture), (b) ≥ 1 s of exact digital zeros, (c) `read()` errors such as `ERROR_DEAD_OBJECT` → microphone re-opened with backoff, (d) microphone busy at open → retry with backoff, (e) process death detected at next start, with the `ApplicationExitInfo` reason, (f) delivery gaps vs wall clock |
| Audio focus | Optional (off by default). Focus controls **playback**, not capture; holding it would duck other apps for the whole test. When switched on, focus changes are logged |
| Samsung battery | Shows `isIgnoringBatteryOptimizations`, `isBackgroundRestricted` and power-save mode; buttons open the exemption dialog and App info → Battery |
| Restart | `BootReceiver` posts a "tap to resume" notification. The user must tap it **and** confirm in a dialog. The microphone is never started from boot |
| Phone call | `TelephonyCallback` call state (with permission) and `AudioManager` mode listener (no permission). A new WAV segment starts at every call start and end (`*_CALL.wav`). In-call level, non-silent ratio and silencing are counted |
| Other party's audio | `CallAudioProbe` asks the public API to open `VOICE_CALL`, `VOICE_DOWNLINK`, `VOICE_UPLINK`, `VOICE_COMMUNICATION` and logs the outcome. It makes no attempt to work around a refusal |
| Local only | No `INTERNET` permission in the app. Report is shared only when the user taps Export |

Verified in the build environment: Gradle build succeeds, Android lint reports
**0 errors**, 3/3 JVM unit tests pass (WAV format, crash-safe header, duration
formatting), APK is v2-signed and declares targetSdk 37.

---

## 2. Android platform rules that decide feasibility

These are documented Android behaviors. They are the reason for the design
choices and the expected results in section 3.

| Rule | Since | Effect on an always-listening assistant |
|---|---|---|
| Apps in the background cannot capture audio; capture needs a visible activity or a foreground service | Android 9 | A foreground service with a persistent notification is mandatory |
| "While-in-use" access: a foreground service gets the microphone only if it was started while the app was visible | Android 11 | The user must start listening from the app UI. The system cannot silently restart it later |
| Foreground service type `microphone` and `FOREGROUND_SERVICE_MICROPHONE` permission are required | Android 14 | Implemented. Starting the service from the background is refused |
| `BOOT_COMPLETED` receivers may not start a `microphone` foreground service | Android 15 (target 35+) | **Listening cannot resume by itself after a restart.** The user must tap a notification or open the app |
| Microphone privacy indicator (green dot) and Quick panel **Mic access** toggle | Android 12 | Always visible to the user. If the user turns mic access off, apps receive silence |
| Concurrent capture policy: when two apps capture, Android chooses which one receives audio; the other gets silence | Android 10 | Other recording apps, voice assistants and calls can silence us. Measured as interruptions |
| `VOICE_CALL`, `VOICE_DOWNLINK`, `VOICE_UPLINK` sources need `CAPTURE_AUDIO_OUTPUT`, a system-only permission that ordinary apps cannot hold | Long-standing | An ordinary app **cannot get the other party's call audio** through Android |
| Google Play policy does not allow the Accessibility API to be used for call recording | Play policy, 2022 | The old Accessibility workaround is not a legitimate option, and the app does not use it |

Not yet confirmed for Android 17 / One UI on the S25 Ultra: whether any new
restriction affects long-running microphone services. The test log and
`ApplicationExitInfo` reasons in the report will show it if one applies.

---

## 3. Expected result per scenario (to be verified on the device)

| # | Scenario | Expected on S25 Ultra | Main risk |
|---|---|---|---|
| 1 | Foreground recording | Works | None expected |
| 2 | Screen locked | Works while the foreground service runs and the partial wake lock is held | Samsung battery restrictions if the app is not set to **Unrestricted** |
| 3 | Other apps in use | Works for ordinary apps. Silenced while another app records (camera video, voice recorder, voice notes, assistants, VoIP calls), recovering after | Number and length of silencing periods |
| 4 | 60 minutes continuous | Expected to work with **Unrestricted** battery. Storage about 115 MB/h | Samsung "Sleeping apps", Device Care cleanup, heat and battery drain (measure) |
| 5 | Interruption and recovery | Silencing and recovery are detected automatically. Swipe from Recents should not stop it. **Force stop** ends it; recovery needs the user | How Samsung's memory cleanup treats the service |
| 6 | Screen off / on | Works, no interruption expected | Same as 2 |
| 7 | Restart | Recording stops. A "tap to resume" notification appears; the user resumes in 2 taps. **Automatic resume is not possible** (Android 15+ rule) | Notification delayed if the app is in Deep sleeping apps |
| 8 | Cellular call, user's microphone | Unknown until tested: the app's capture is most likely **silenced** for the duration of the call (call capture has priority). It may also receive the user's voice | Must be measured. Do not assume |
| 9 | Other party's voice | **Not available** via `VOICE_CALL` / `VOICE_DOWNLINK` (expected: REFUSED). At most, faint acoustic pickup on speakerphone if the mic is not silenced | Legal: consent of all parties |

---

## 4. Legal and supported alternatives for call audio

If section 5 confirms that the app cannot get the other party's audio, these are
the legitimate options. None of them should be built before legal review.

| Option | How it works | Limits |
|---|---|---|
| **Samsung Phone app built-in call recording** (if offered on this device and region) | The dialer itself records with the system permission. The user then shares the file with the assistant | Region-dependent; manual import; the user must inform the other party |
| **Speakerphone + the phone's own microphone** | The assistant hears both sides acoustically | Only if Android does not silence our capture during calls (scenario 8 tells us). Lower quality; the other party must consent |
| **Separate external recorder or second device** near the speakerphone | Independent of Android's call restrictions | Extra hardware; quality; consent |
| **VoIP / meeting platforms with consent-based recording** (Teams, Zoom, Google Meet) | The platform records with a notice to all participants; the transcript is imported by API | Not for ordinary cellular calls |
| **Carrier or business telephony recording** (cloud PBX) | Recording happens in the network, with an announcement | Contract with a provider; business numbers |
| **Call summary by the user** | After the call the user dictates notes to the assistant | No third-party audio at all; the safest option |

**Legal note (to confirm with legal counsel before any call feature):** recording a
phone conversation without the consent of all parties may be a criminal offence
in Egypt. The protections usually cited are Article 57 of the 2014 Constitution
(privacy of communications), Penal Code Articles 309 bis and 309 bis (A)
(recording or using private conversations without consent), and the Personal
Data Protection Law No. 151 of 2020 (voice is personal data). These references
are provided as pointers for review, not as legal advice.

---

## 5. Device results (fill in after testing on the S25 Ultra)

| Field | Value |
|---|---|
| One UI version / Android version / API | |
| Security patch / build | |
| Test dates | |
| Battery setting during test | |

| # | Scenario | Measured evidence (from exported report) | Verdict |
|---|---|---|---|
| 1 | Foreground | | |
| 2 | Screen locked | | |
| 3 | Other apps | | |
| 4 | 60 min continuous | Longest run: · Gaps: · Battery %/h: | |
| 5 | Interruption / recovery | | |
| 6 | Screen off / on | | |
| 7 | Restart + user resume | | |
| 8 | Call – user's mic | Handset: · Speaker: · Bluetooth: | |
| 9 | Call – other party | Probe: · Audible in WAV: | |

Process exit reasons observed (from report): ____________________

---

## 6. GO / NO-GO

### Decision rules

| Condition after device tests | Decision |
|---|---|
| Scenarios 1, 2, 3, 4, 6 PASS, scenario 5 recovers automatically from silencing, scenario 7 resumes with user taps, battery drain acceptable (target: ≤ 5 %/hour, to be agreed) | **GO** for the assistant's core: listening to the **user's own voice**, visibly, with a notification |
| Any of 1, 2, 4 or 6 FAIL even with Unrestricted battery (Samsung kills the service, gaps, silence while locked) | **NO-GO** for 24/7 listening on this device; consider push-to-talk or scheduled listening |
| Scenario 8 shows the mic is silenced during calls | Expected. The assistant must pause during calls and say so. Not a blocker |
| Scenario 9 shows the other party's audio is unavailable | Expected. **NO-GO for any call-recording feature** built on ordinary microphone access; use only the alternatives in section 4 after legal review |

### Provisional recommendation (before device testing)

**Conditional GO** for a user-controlled, always-visible assistant that listens to
the **user's own speech** through a microphone foreground service, **subject to
scenarios 1–7 passing on the S25 Ultra**.

**NO-GO** for capturing the other party's voice in cellular calls. Android
reserves call-audio sources for system apps, and this project will not bypass
that.

Design consequences that are already certain and should be accepted before
Phase 2:

1. The notification and the green privacy dot are always visible. This is the
   required, honest state of an always-listening app on Android.
2. After every restart or force stop, the user must tap once to resume listening.
3. Other recording apps, voice assistants and calls will interrupt listening. The
   assistant must detect this and resume by itself when allowed.
4. 24/7 audio at 115 MB/hour cannot be kept as raw files. Phase 2 needs
   on-device voice-activity detection and rolling deletion, plus a clear
   retention policy.

**Next step:** install the APK on the S25 Ultra, run `TEST_CHECKLIST.md` (about
3–4 hours including the 60-minute test), export the diagnostic report and fill in
section 5. The final GO / NO-GO is made from those results only.
