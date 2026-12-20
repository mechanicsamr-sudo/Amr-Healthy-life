# Phase 1 Report – Foundation

App: AI Personal Life Companion `com.amr.companion` 0.1.1-phase1 (versionCode 2)
APK: `dist/AiLifeCompanion-phase1-v0.1.1.apk` (debug build, 32 MB)
Target: Android 17 (targetSdk 37), runs on Android 13+ (minSdk 33)

## 1. Verification status

Status levels: **Implemented** → **Build verified** → **Unit tested** → **Emulator tested** → **Physical device tested** → **Production verified**.
Nothing in this phase has reached "emulator tested" or beyond: the build
environment has no Android emulator (no hardware virtualization) and no device.

| Feature | Implemented | Build verified | Unit tested | Emulator | Physical device |
|---|---|---|---|---|---|
| Home screen with large character, state label, talk bar | ✅ | ✅ | – | ❌ not run | ⏳ to test |
| Character selection (female/male) and customization (name, personality, style, reply language, reply length) | ✅ | ✅ | ✅ prompt mapping | ❌ | ⏳ |
| Custom portrait from phone gallery | ✅ | ✅ | – | ❌ | ⏳ |
| 7 avatar states (idle, listening, processing, thinking, speaking, interrupted, error) | ✅ | ✅ | – | ❌ | ⏳ |
| Character change keeps conversations | ✅ (by design) | ✅ | – | ❌ | ⏳ |
| Text conversation with Claude, streaming | ✅ | ✅ | ✅ history builder | ❌ | ⏳ needs your key |
| Immediate stop of a reply | ✅ | ✅ | – | ❌ | ⏳ |
| Error handling (no key, invalid key, rate limit, network, overload) with retry | ✅ | ✅ | ✅ error parsing | ❌ | ⏳ |
| Conversation history (persist, list, new conversation) | ✅ | ✅ | – | ❌ | ⏳ |
| Arabic RTL / English LTR, per-app language | ✅ | ✅ | – | ❌ | ⏳ |
| Dark / light / system theme | ✅ | ✅ | – | ❌ | ⏳ |
| Encrypted API key storage, test connection | ✅ | ✅ | – | ❌ | ⏳ |
| Usage tokens and cost estimate | ✅ | ✅ | ✅ | ❌ | ⏳ |
| Export conversations (JSON) / delete all | ✅ | ✅ | – | ❌ | ⏳ |
| My Day, Memory, Insights | Placeholder screens (Phases 4, 3, 7) | ✅ | – | – | – |
| Voice conversation, lip-sync | ❌ Phase 2 (mic button visibly off) | – | – | – | – |

Automated results (2026-12-20): **10/10 unit tests passed** (`ConversationHistoryTest` 5,
`PromptBuilderTest` 2, `UsageCostTest` 3). Android lint: **0 errors** in all 5 modules
(5 warnings in `:app`: unused resources, plural candidate). Screenshot tests
(Robolectric + Roborazzi) were attempted but could not run: the native graphics
runtime download is blocked by this environment's network. No screen has been
visually checked yet.

## 2. Physical-device test checklist (S25 Ultra)

| # | Test | Pass criterion | Result |
|---|---|---|---|
| 1 | Install APK, open | Onboarding appears in Arabic, RTL | |
| 2 | Switch language to English and back | Whole UI flips LTR/RTL; choice survives restart | |
| 3 | Choose male, then female; set a name | Home shows the chosen bust and name | |
| 4 | Settings → Character → Choose portrait | Portrait appears in the circle, animates (breathing/sway) | |
| 5 | Save API key, Test connection | "Connected ✓ (claude-opus-5-5)" | |
| 6 | Send an Egyptian Arabic message with English technical terms | Reply in Egyptian Arabic, terms kept in English; avatar goes Processing → Thinking → Speaking → Ready | |
| 7 | Ask something long, press Stop mid-reply | Reply stops within ~1 s, marked "(stopped)", avatar "Stopped" | |
| 8 | Ask "what did we discuss last week?" in a new conversation | Assistant says it has no memory of earlier conversations (no invented answer) | |
| 9 | Change character gender/name, open Chat | Same conversation history still there | |
| 10 | Airplane mode, send | Network error card with Retry; Retry works after reconnecting | |
| 11 | Remove key, send | "Add your Claude API key" card with Open settings | |
| 12 | Kill the app during a reply, reopen | Partial reply shown as stopped, app works | |
| 13 | Light / dark theme | Both readable | |
| 14 | Export conversations | JSON share sheet opens; file contains the messages | |
| 15 | Delete all | History empty; usage resets | |

## 3. Permissions matrix

| Permission | Phase | Purpose | Status |
|---|---|---|---|
| `INTERNET` | 1 | Reach the AI provider | **Requested now (only permission)** |
| `RECORD_AUDIO` | 2 | Voice conversation | Not requested |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK` | 5 | Continuous listening with visible notification | Not requested |
| `POST_NOTIFICATIONS` | 4 | Reminders, follow-ups, recording notification | Not requested |
| `SCHEDULE_EXACT_ALARM` or WorkManager | 4 | Reminder timing | Not requested |
| `SYSTEM_ALERT_WINDOW` (user-granted overlay) | 5 | Optional floating companion | Not requested |
| Notification listener access (user-granted in Settings) | 6 | WhatsApp messages exposed in notifications | Not requested |
| `READ_CALENDAR` / `WRITE_CALENDAR` or OAuth | 6 | Calendar | Not requested |
| `READ_PHONE_STATE` | 5 | Detect calls to pause listening | Not requested |
| `USE_BIOMETRIC` | 7 | App lock | Not requested |

## 4. Known limitations (Phase 1)

1. **No realistic portraits are bundled.** Image generation is disabled for this
   organization's Canva account, and photos of real people were deliberately not
   used. The app ships a neutral placeholder bust and lets you pick your own
   portrait (only images you have the right to use).
2. **No blinking, lip-sync or facial expressions.** A still image cannot do them
   honestly. The renderer animates breathing, head sway and state rings only.
   Realistic talking avatars need a streaming-avatar service or pre-rendered video;
   options and prices will be evaluated in Phase 2 (not quoted here).
3. **"Listening" in Phase 1 means "you are typing".** There is no microphone yet.
4. **No long-term memory.** The assistant knows only the current conversation and
   is instructed to say so.
5. **Key on device.** Suitable for personal testing only. Anyone with the
   unlocked phone can use the app and the key's credit. A backend is required
   before sharing the app.
6. **APK size 32 MB** (debug, no code shrinking): the official Anthropic SDK is
   large. R8 shrinking needs device verification because the SDK uses JSON
   reflection; planned once a device test loop exists.
7. Cost shown is an **estimate** from Anthropic's published per-token prices,
   applied to the currently selected model. Real billing is in the Anthropic console.
8. Prompt caching is not used yet (system prompt is below the minimum cacheable size).

## 5. Security notes

- The API key is encrypted with AES-256-GCM using a non-exportable Android
  Keystore key; only ciphertext is stored, in app-private storage. It is never
  logged, never in the repo or APK (checked: no `sk-ant-` string in the dex).
- `allowBackup=false` and data-extraction rules exclude all app data from cloud
  backup and device transfer.
- Network: HTTPS only, through the official SDK, to Anthropic's API.
  No analytics, no other endpoints.
- Data stays on the phone in the app's private database. Export is explicit
  (share sheet); delete-all is confirmed.
- No user data is used for model training by this app. (Anthropic's own API data
  policy applies to messages sent to the API.)
- The test signing key `companion-test.keystore` is committed on purpose so
  rebuilds install over each other. It must never sign a public release.
- Not yet implemented (planned): app lock, database encryption, backend auth,
  consent management for recordings.

## 6. Next phase plan – Phase 2 (Voice companion)

1. Decide STT/TTS: compare on-device Android `SpeechRecognizer`/TTS (Egyptian
   Arabic quality, offline) vs cloud services; measure latency on the S25 Ultra.
2. Push-to-talk first, then hands-free with voice activity detection; barge-in
   (user speech stops TTS immediately).
3. Drive LISTENING / SPEAKING states and `speechLevel` from real audio levels.
4. Voice selection per character (stored field already exists).
5. Lip-sync assessment: evaluate 2–3 talking-avatar approaches for Arabic lip-sync,
   latency and monthly cost, then decide with you before integrating.
6. `RECORD_AUDIO` with clear in-app indicator and immediate stop.
7. Before Phase 2: your device results for the checklist above.

## 7. Device feedback log

| Date | Build | Observation (S25 Ultra) | Action |
|---|---|---|---|
| 2026-12-20 | 0.1.0 | App installs and opens; Arabic RTL onboarding renders. On the key step the keyboard covered the Skip/Back buttons. | 0.1.1: action buttons moved to a fixed bar above the keyboard; key field gets Paste button, keyboard "Done" saves the key, autocorrect off, hint if the key does not start with `sk-ant-`. Not yet re-tested on device. |
