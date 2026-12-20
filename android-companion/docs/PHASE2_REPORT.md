# Phase 2 Report – Voice Companion

App: AI Personal Life Companion `com.amr.companion` 0.2.0-phase2 (versionCode 3)
APK: `dist/AiLifeCompanion-phase2-v0.2.0.apk` (debug build, 32 MB). Installs over Phase 1 and keeps data.
Date: 2026-12-20

## 1. What Phase 2 adds

| Feature | How it works |
|---|---|
| Talk to the character | Mic button on Home and in Chat. Tap, speak, tap ✓ (or just stop talking). The live transcript shows while you speak. |
| Speech recognition (STT) | Android `SpeechRecognizer`. Tries the **on-device** recognizer first. Listens in Egyptian Arabic (`ar-EG`) or English (`en-US`), following the character's reply language. |
| Spoken replies (TTS) | Android `TextToSpeech`, using the phone's engine (Google or Samsung). The reply is spoken **sentence by sentence while it streams**, so speech starts before the whole reply is generated. Arabic sentences use the Arabic voice and English sentences the English voice. |
| Spoken style | Voice turns tell Claude that the reply will be read aloud: short sentences, no Markdown or lists. Claude is also told the text came from speech recognition, so it asks when a term seems misheard. |
| Interrupt (barge-in by tap) | While the character speaks: tapping the **mic** stops it at once and starts listening; tapping the **character** or **Stop** stops it. |
| Continuous conversation | Optional (chip on Home, or Settings). After a spoken reply, listening starts again by itself. It stops after a silence or no-match, when you leave the app, or with Stop. |
| Avatar states from real audio | **Listening:** the ring follows microphone loudness. **Processing:** after you stop speaking. **Thinking:** while waiting for the reply. **Speaking:** while audio plays, with a pulse per spoken word. **Stopped:** after an interrupt. |
| Subtitles | The sentence being spoken is shown under the character. |
| Voice settings | **When to speak replies:** for voice turns / always / never. **Recognition mode:** on-device first / on-device only. **Language check:** whether `ar-EG` and `en-US` are installed on the device, with a Download button. **Voices:** pick the Arabic and English voice, test each. **Sound:** speed and pitch. **Phone voice settings:** shortcut to the phone's own voice settings. |
| Problem messages | Clear messages for each voice problem, each with its fix button: <br>• **Not heard:** nothing was recognised. <br>• **Language missing:** with a Download button. <br>• **No recognizer** on the phone. <br>• **Network:** recognition needs the internet. <br>• **Busy:** the recognizer is in use. <br>• **Permission denied:** opens app settings. <br>• **No voice installed:** opens the phone's text-to-speech settings. |

## 2. Verification status

There is still no emulator or phone in the build environment, so nothing has reached "emulator tested" or beyond. Speech recognition and TTS can only be verified on the phone.

| Feature | Implemented | Build verified | Unit tested | Emulator | Physical device |
|---|---|---|---|---|---|
| Mic permission flow (ask on first tap, denied → settings) | ✅ | ✅ | – | ❌ | ⏳ |
| On-device recognition, Egyptian Arabic | ✅ | ✅ | – | ❌ | ⏳ (depends on phone's language pack) |
| Fallback to phone speech service | ✅ | ✅ | – | ❌ | ⏳ |
| English recognition | ✅ | ✅ | – | ❌ | ⏳ |
| Sentence-by-sentence speech while streaming | ✅ | ✅ | ✅ sentence splitter (8 tests) | ❌ | ⏳ |
| Markdown removed before speaking | ✅ | ✅ | ✅ | ❌ | ⏳ |
| Arabic / English voice per sentence | ✅ | ✅ | ✅ script detector | ❌ | ⏳ |
| Spoken-style prompt in voice turns | ✅ | ✅ | ✅ | ❌ | ⏳ |
| Interrupt by tap (mic / character / Stop) | ✅ | ✅ | – | ❌ | ⏳ |
| Continuous conversation | ✅ | ✅ | – | ❌ | ⏳ |
| Mic closes when leaving the app | ✅ | ✅ | – | ❌ | ⏳ |
| Avatar states from real audio levels | ✅ | ✅ | ✅ level mapping | ❌ | ⏳ |
| Voice selection, speed, pitch, test | ✅ | ✅ | – | ❌ | ⏳ |
| Language-support check and download | ✅ | ✅ | – | ❌ | ⏳ |
| Lip-sync, blinking, facial expressions | ❌ not built (see §5) | – | – | – | – |
| Voice barge-in (talking over the character) | ❌ not built (see §5) | – | – | – | – |

Automated results: **19/19 unit tests passed**:

| Test class | Tests |
|---|---|
| SpeechTextTest | 8 |
| ConversationHistoryTest | 5 |
| PromptBuilderTest | 3 |
| UsageCostTest | 3 |

**Android lint:** 0 errors in all 6 modules, and 6 warnings in `:app`:
- 4 unused strings
- 1 plural candidate
- 1 KTX style hint

**APK badging:**
- Permissions are `INTERNET` and `RECORD_AUDIO`, plus Android's own internal receiver permission. Nothing else.
- targetSdk is 37.

## 3. Physical-device test checklist (S25 Ultra)

Run Phase 1 checklist items 5–7 first (key, chat, stop). Then:

| # | Test | Pass criterion | Result |
|---|---|---|---|
| V1 | Tap mic on Home the first time | Android asks for microphone permission; after Allow, "Listening…" and the green privacy dot appear | |
| V2 | Settings → Voice → Check language support | Shows status for ar-EG and en-US; note what it says | |
| V3 | Say in Egyptian Arabic: "فكرني إيه أهم حاجة أعملها في الـ submittals النهارده" | Transcript appears live; reply is spoken in Arabic; avatar goes Listening → Processing → Thinking → Speaking → Ready | |
| V4 | Measure time from end of your speech to first spoken word | Note seconds (target under ~4 s on 5G/Wi-Fi) | |
| V5 | While it speaks, tap the mic | Speech stops immediately; listening starts | |
| V6 | While it speaks, tap the character | Speech stops; state "Stopped" | |
| V7 | Turn on "Continuous conversation", talk 3 turns | Listens again after each reply; stops when you stay silent | |
| V8 | While listening, press Home button / lock screen | Mic closes (green dot disappears) | |
| V9 | English: set reply language English, ask in English | English recognition and English voice | |
| V10 | Mixed reply with English terms (BOQ, chiller) | Terms read understandably by the Arabic voice; note quality | |
| V11 | Settings → Voice: pick each Arabic voice, Test | Voices change; note the best male and female voice names | |
| V12 | Airplane mode, then talk | On-device: recognition may still work; reply shows network error card | |
| V13 | Deny permission, then tap mic | Message with "Open app settings" | |
| V14 | Settings → Privacy → Permission manager → Microphone | App listed under "Allowed only while using the app" | |

## 4. Permissions matrix (updated)

| Permission | Phase | Purpose | Status |
|---|---|---|---|
| `INTERNET` | 1 | Reach the AI provider | Requested |
| `RECORD_AUDIO` | **2** | Voice conversation while the app is on screen | **Requested now** (runtime, at first mic tap) |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK` | 5 | Continuous listening with visible notification | Not requested |
| `POST_NOTIFICATIONS` | 4 | Reminders and follow-ups | Not requested |
| `SYSTEM_ALERT_WINDOW` | 5 | Optional floating companion | Not requested |
| Notification listener (user-granted) | 6 | WhatsApp messages exposed in notifications | Not requested |
| Calendar / email via OAuth | 6 | Integrations | Not requested |
| `READ_PHONE_STATE` | 5 | Pause listening during calls | Not requested |
| `USE_BIOMETRIC` | 7 | App lock | Not requested |

## 5. Known limitations (Phase 2)

1. **No lip-sync.** The character's mouth does not move. The ring pulses per spoken word, using the TTS word-boundary callbacks. This is not lip-sync and the app does not claim it is. Real lip-sync needs either a talking-head service or an animated avatar rig; see §7.
2. **Voice barge-in is tap-only.** Talking over the character does not stop it. With the speaker on, the microphone would hear the character's own voice. Reliable voice barge-in needs echo cancellation, and Android's SpeechRecognizer gives no control over that. Planned for assessment with a custom audio pipeline in Phase 5.
3. **Egyptian dialect voice.** Phone Arabic voices are mostly Modern Standard Arabic. Egyptian colloquial text is read with a formal accent. Natural Egyptian voices need a cloud TTS; options are in §7.
4. **Recognition quality depends on the phone.** It depends on the recognizer and language pack installed. On-device `ar-EG` may not be installed or may not be offered. With "On-device first", the app then uses the phone's speech service (Google or Samsung), which can send audio to that provider. The settings screen says this and shows which engine was used last. "On-device only" never does.
5. **Mixed Arabic–English speech.** With `ar-EG` recognition, English technical words may be misrecognised. The prompt asks Claude to check rather than guess.
6. **No background listening.** Leaving the app closes the mic. A spoken reply already in progress keeps playing. Always-on listening is Phase 5, with a visible notification.
7. Everything above is **untested on a device** until the checklist in §3 is run.

## 6. Security and privacy notes

- **No audio is saved.** The app does not record. Audio goes only to the speech recognizer, and only the transcript text becomes part of the conversation.
- **The microphone opens only after a user action:**
  - a mic tap, or
  - the next turn in continuous mode, which the user turned on.
  - It never opens in the background, and Android shows its green privacy indicator while it is on.
- **On-device recognition is the default first choice.** When the phone's speech service is used, the settings say so, and "On-device only" prevents it.
- **Spoken replies stay on the phone.** They are generated by the phone's TTS engine and nothing is sent to a third party. Network voices (marked "(internet)") are the exception: they use the TTS provider's servers.
- **Earlier protections are unchanged:**
  - the key is kept in the Keystore;
  - no backups;
  - export and delete are still available.

## 7. Next phase plan – Phase 3 (Personal memory), and voice/avatar decisions

**Phase 3 (Memory):**
- **Memory records.** Each record holds:
  - category, content and source (which conversation);
  - people and project;
  - confidence and status (suggested / confirmed);
  - retention.
- **Suggested memories.** Claude proposes memories from a conversation (structured output) and the user approves them. Nothing is saved automatically.
- **Memory screen:** search, edit, delete, and "why do you remember this".
- **Use in prompts.** Only confirmed memories are retrieved into prompts and cited as "you told me on <date>".
- **Encryption.** The local database is encrypted before memory goes in (SQLCipher or Keystore-wrapped key).

**Decisions needed from you (no prices quoted here until checked):**
1. **Natural Egyptian voice.** Keep the phone voices (free, on-device) or add a cloud TTS with Arabic neural voices. Cloud TTS means a monthly cost per character spoken and audio text sent to that provider. I will compare 2–3 providers with real published prices before you decide.
2. **Talking face (lip-sync).** Options to evaluate:
   - a streaming talking-avatar service: photorealistic, per-minute cost, needs a backend;
   - a 2D animated rig with visemes driven by TTS timing: runs on the phone, stylised rather than photorealistic;
   - pre-rendered short video loops of a licensed portrait: realistic idle and talking, but not true lip-sync.
3. **Your results for the §3 checklist.** These decide whether on-device `ar-EG` is good enough or a cloud STT is needed.
