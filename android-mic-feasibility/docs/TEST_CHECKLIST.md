# Test Checklist – Microphone Feasibility, Phase 1

**Device:** Samsung Galaxy S25 Ultra  **Tester:** ____________  **Date:** ____________

Run every test on the **physical phone**. Emulator results do not count.
The app shows evidence for each scenario; **you** set the verdict (tap the
grey chip: NOT TESTED → PASS → FAIL → PARTIAL). Export the report after each
test day.

## 0. Record the device baseline

| # | Check | Result |
|---|---|---|
| 0.1 | Settings → About phone → Software information: **One UI version** | |
| 0.2 | **Android version** (the report also prints `Build.VERSION.RELEASE` and API level; confirm it says 17 / API 37) | |
| 0.3 | Security patch level and build number | |
| 0.4 | Free storage (≥ 2 GB recommended) | |
| 0.5 | First-run setup from README done: Microphone, Phone and Notifications allowed; Battery = **Unrestricted**; not in Sleeping / Deep sleeping apps; Power saving OFF | |
| 0.6 | Quick panel **Mic access** toggle is ON (if OFF, Android feeds silence) | |
| 0.7 | Battery level at start: ____ % | |

## 1. Foreground recording

| Step | Expected evidence | ✔ |
|---|---|---|
| Press **Start Test**. Talk normally for 2 min with the app open. | Pill shows **● MIC ON · REC**; meter moves with your voice; scenario 1 shows ≥ 00:01:00, non-silent ≈ 100 % | |
| Check the status bar | Green **microphone privacy dot** visible; notification "● Microphone test RECORDING" with **STOP RECORDING** | |
| Pull the recording later and listen | Your voice is clear | |

## 2. Screen locked

| Step | Expected evidence | ✔ |
|---|---|---|
| While recording, press the side key to lock. Speak near the phone for 5 min. Do not touch it. | | |
| Unlock and open the app | Scenario 2: ≥ 00:05:00 locked audio, non-silent ≥ 90 %, no ANOMALY. Log shows "Screen OFF" and "Screen ON" | |
| Listen to the WAV covering that period | Your voice is present while locked | |

## 3. Using other applications

| Step | Expected evidence | ✔ |
|---|---|---|
| While recording, press Home. Use Chrome, WhatsApp text, Camera **photo** mode, YouTube and Maps for 10 min in total. | | |
| Return to the app | Scenario 3: background audio ≥ 00:10:00, non-silent ≥ 90 % | |
| Note which apps caused **MIC SILENCED** or **NO AUDIO** (look at the log times). Test separately: Camera **video** recording, Samsung Voice Recorder, WhatsApp voice note, Google Assistant / Gemini / Bixby, a WhatsApp voice call | Record each app's effect: | |

| Other app | Our audio continued / silenced / error | Recovered by itself? |
|---|---|---|
| Camera video | | |
| Samsung Voice Recorder | | |
| WhatsApp voice note | | |
| Gemini / Bixby voice | | |
| WhatsApp / Teams voice call | | |

## 4. Continuous recording ≥ 60 minutes

| Step | Expected evidence | ✔ |
|---|---|---|
| Start a test, lock the phone, leave it on a table for **at least 65 minutes** (normal room sound). Do not open other recording apps. | | |
| Unlock and check | Scenario 4: longest uninterrupted run ≥ 01:00:00, gaps = 0. Interruptions = 0 | |
| Battery used during the hour: ____ % (start − end) | | |
| Phone temperature: normal / warm / hot | | |
| Optional: repeat overnight (8 h) and note battery drain and process deaths | | |

## 5. Interruption and recovery

| Step | Expected evidence | ✔ |
|---|---|---|
| a. While recording, open **Samsung Voice Recorder** and record 30 s, then close it | Log shows SILENCED or digital silence, then RECOVER. Interruptions +1, recoveries +1 | |
| b. Switch the Quick panel **Mic access** OFF for 20 s, then ON | Interruption, then recovery logged | |
| c. Swipe the app away from Recents | Recording **continues** (notification stays) | |
| d. Settings → Apps → Mic Feasibility Test → **Force stop** | Recording stops. Re-open the app: it shows "INTERRUPTED", the log shows "previous process ended … reason=USER_REQUESTED". Press **Resume Test**: recording resumes, recoveries +1 | |
| e. Device Care → Memory → **Clean now** | Record whether Samsung stopped the service: | |

## 6. Screen off / on cycles

| Step | Expected evidence | ✔ |
|---|---|---|
| While recording: lock and unlock 10 times, about 30 s each, speaking each time | Scenario 6: screen off ≥ 10, on ≥ 10, locked audio non-silent ≥ 90 %, no new interruptions | |
| Let the screen time out on its own once | Same | |

## 7. Device restart with user-authorized reactivation

| Step | Expected evidence | ✔ |
|---|---|---|
| While recording, **restart** the phone (side key → Restart) | | |
| After boot, unlock | A notification **"Microphone test stopped – The phone restarted"** appears. The microphone is **OFF** (no green dot) | |
| Tap the notification | App asks **"Resume microphone recording?"** | |
| Tap **Resume recording** | Recording resumes. Scenario 7: restarts 1, resumed after restart 1 | |
| Note the time from boot to notification: ____ s | | |
| Repeat once with **Power off → Power on** | Same | |

The app must **never** start the microphone by itself after a restart. If it does, mark FAIL.

## 8. Microphone during an ordinary cellular call

**Before you start:** tell the other person that the call is a test and is recorded, and get their agreement. Delete the recordings afterwards.

| Step | Expected evidence | ✔ |
|---|---|---|
| Start a test. Place a normal cellular call (not WhatsApp) to a consenting person, **handset** mode (phone at your ear), 2 min. You speak for the first minute; the other person speaks for the second minute. | Status "Phone call test: IN CALL"; a file ending in `_CALL.wav` is created | |
| Repeat with **speakerphone** for 2 min | New `_CALL.wav` file | |
| Repeat with **Bluetooth earbuds** (if available) | New `_CALL.wav` file | |
| During each call, record what the app showed: | Mic: ON / SILENCED / NO AUDIO; level in dBFS | |
| After the call | Scenario 8: in-call audio duration, non-silent %, silenced count | |

| Call mode | App status during call | Non-silent % | Your voice in WAV? | Other party's voice in WAV? |
|---|---|---|---|---|
| Handset | | | | |
| Speakerphone | | | | |
| Bluetooth | | | | |

## 9. Can the app get the other party's voice?

| Step | Expected evidence | ✔ |
|---|---|---|
| During a consented call, press **Probe call-audio sources** | Log lists the result for VOICE_CALL, VOICE_DOWNLINK, VOICE_UPLINK and VOICE_COMMUNICATION | |
| Expected per Android rules: VOICE_CALL / DOWNLINK / UPLINK **REFUSED** (they need a system-only permission) | Write the actual result: | |
| Listen to the handset `_CALL.wav`: is the other party audible? | Yes / No / faint (leaking from the earpiece) | |
| Listen to the speakerphone `_CALL.wav`: is the other party audible? | Yes / No (acoustic pickup only, quality: ____) | |
| Check the Samsung **Phone** app → Settings → **Record calls**: is it offered on this device/region? | Yes / No | |

## 10. Wrap-up

| # | Action | ✔ |
|---|---|---|
| 10.1 | Set all 9 verdicts in the app | |
| 10.2 | **Export Diagnostic Report** and keep it with this checklist | |
| 10.3 | Pull the recordings you need, then **delete all call recordings** | |
| 10.4 | Fill in the Results section of `TECHNICAL_REPORT.md` and decide GO / NO-GO | |
