# AI Life Intelligence (Android) – Phases 4–5

An AI-powered life intelligence and personal memory system for Android, in
Egyptian Arabic and English, built in phases. Product Direction V2 removed the
virtual character: this is a conventional app.

**Phases delivered**
- **Phase 1, Foundation:**
  - Arabic RTL / English LTR, dark and light themes.
  - Streaming text chat with Claude.
  - Conversation history, export and delete.
- **Phase 2, Voice:**
  - Talk in Egyptian Arabic or English; replies are spoken sentence by sentence.
  - Interrupt by tap.
  - Hands-free mode.
- **Phase 3, Personal memory:**
  - Claude suggests facts, decisions, commitments, deadlines, people and projects from your conversations. Each suggestion carries its source sentence and is marked stated or inferred.
  - You confirm, edit or reject each one.
  - Confirmed memory is searchable (Arabic and English) and used in chat.
  - Includes the Dashboard, Memory, Tasks, Projects, Conversations and Integrations screens.
- **Phase 4, Listening mode:**
  - You start it, after consent. It runs as a visible foreground service with a notification, Stop, a time limit and an optional schedule reminder.
  - It pauses during calls and voice chat. Calls are not recorded.
  - On-device transcription (Arabic or English), split into conversations.
  - Claude summaries and memory and task suggestions for your review.
  - Timeline with transcript search. Transcripts are stored encrypted (SQLCipher).
- **Phase 5, Tasks:**
  - Tasks with status, owner, due date and source, created from confirmed commitments.
  - Status suggestions backed by evidence, which you confirm.

**Files**
- APK: [`dist/AiLifeCompanion-phase5-v0.5.0.apk`](dist/AiLifeCompanion-phase5-v0.5.0.apk)
  (SHA-256 `80a407cd2f59192fc4702bddf0a7d0a822f643b40d456b28763cd5f3a0b3f3f4`)
- Product direction, architecture, roadmap and limitations: [`docs/PRODUCT_DIRECTION_V2.md`](docs/PRODUCT_DIRECTION_V2.md)
- Phase reports: [`docs/PHASE1_REPORT.md`](docs/PHASE1_REPORT.md),
  [`docs/PHASE2_REPORT.md`](docs/PHASE2_REPORT.md), [`docs/PHASE3_REPORT.md`](docs/PHASE3_REPORT.md),
  [`docs/PHASE4_5_REPORT.md`](docs/PHASE4_5_REPORT.md).
  Each covers test status, the device checklist, permissions, limitations, security and the next phase.

**Status**
- Implemented and the build is verified.
- Unit tests pass (41/41).
- Lint shows 0 errors.
- **Not yet tested on an emulator or a physical device.** No feature is marked PASS.

## Install on the phone (S25 Ultra)

1. Copy the APK to the phone (USB, Google Drive or Quick Share), or with a PC:
   `adb install -r dist/AiLifeCompanion-phase5-v0.5.0.apk`.
   It installs over earlier versions and is meant to keep your conversations.
2. Samsung: if installation is blocked, turn off **Settings → Security and privacy →
   Auto Blocker** while installing (turn it back on afterwards), and allow
   "Install unknown apps" for the app you open the APK from.
3. Play Protect may warn about an unknown developer: choose *Install anyway*.
4. Permissions:
   - Internet.
   - Microphone: asked the first time you tap Talk or start Listening mode. It is used only while voice chat or the listening notification is shown.
   - Notifications: for the listening notification, its Stop button and schedule reminders.
5. For long listening sessions, set the app's battery use to **Unrestricted** (Settings → Apps → the app → Battery).

## First run

1. Choose the app language (Arabic by default).
2. Enter your name. Read what the app does and how it treats your privacy.
3. Paste your Claude API key, or skip and add it later in Settings.
   - Get a key at console.anthropic.com → API Keys.
   - Usage is billed to that account; set a spending limit there.
   - Automatic memory suggestions are extra requests; switch them off in Settings → Memory.
   - The key is stored encrypted, on the phone only.

## Build from source

Requirements: JDK 21, Android SDK with `platforms;android-37.2` and
`build-tools;37.0.0`. Create `local.properties` with `sdk.dir=/path/to/sdk`, then:

```
./gradlew testDebugUnitTest lintDebug assembleDebug
```

**Output and signing**
- The output is `app/build/outputs/apk/debug/app-debug.apk`.
- The debug build is signed with the committed test key `companion-test.keystore`. It is for testing only, never for a public release.
- Using the same key lets new builds install over old ones without losing data.
- The Room schemas are exported to `core/data/schemas/` (used by the migration).

## Modules

| Module | Purpose |
|---|---|
| `app` | Compose UI, navigation, chat orchestration, memory and task services, listening service and schedule, audio summaries, settings, export |
| `ai` | Provider interface, Claude streaming provider, system prompt, history, memory extraction |
| `voice` | Speech recognition, long-form recognizer for listening mode, text-to-speech, sentence streaming |
| `core/data` | Room database (conversations, messages, memories + FTS, tasks), encrypted SQLCipher transcript database, search normalisation, DataStore settings |
| `core/security` | Android Keystore encrypted secret store |

The web apps in the repository root (gym PWA, LIFE OS) and
`android-mic-feasibility/` are separate projects and were not changed.
