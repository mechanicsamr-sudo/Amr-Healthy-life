# AI Life Intelligence (Android) – Phase 3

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

**Files**
- APK: [`dist/AiLifeCompanion-phase3-v0.3.0.apk`](dist/AiLifeCompanion-phase3-v0.3.0.apk)
  (SHA-256 `561ad1f9528b942d03c5d4fe1ae1ccfc40c091911a6a25ae5e3c5207f7072efa`)
- Product direction, architecture, roadmap and limitations: [`docs/PRODUCT_DIRECTION_V2.md`](docs/PRODUCT_DIRECTION_V2.md)
- Phase reports: [`docs/PHASE1_REPORT.md`](docs/PHASE1_REPORT.md),
  [`docs/PHASE2_REPORT.md`](docs/PHASE2_REPORT.md), [`docs/PHASE3_REPORT.md`](docs/PHASE3_REPORT.md).
  Each covers test status, the device checklist, permissions, limitations, security and the next phase.

**Status**
- Implemented and the build is verified.
- Unit tests pass (29/29).
- Lint shows 0 errors.
- **Not yet tested on an emulator or a physical device.** No feature is marked PASS.

## Install on the phone (S25 Ultra)

1. Copy the APK to the phone (USB, Google Drive or Quick Share), or with a PC:
   `adb install -r dist/AiLifeCompanion-phase3-v0.3.0.apk`.
   It installs over earlier versions and is meant to keep your conversations.
2. Samsung: if installation is blocked, turn off **Settings → Security and privacy →
   Auto Blocker** while installing (turn it back on afterwards), and allow
   "Install unknown apps" for the app you open the APK from.
3. Play Protect may warn about an unknown developer: choose *Install anyway*.
4. Permissions:
   - Internet.
   - Microphone: asked the first time you tap Talk, and used only while "Listening" is shown.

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
| `app` | Compose UI, navigation, chat orchestration, memory service, settings, export |
| `ai` | Provider interface, Claude streaming provider, system prompt, history, memory extraction |
| `voice` | Speech recognition, text-to-speech, sentence streaming for speech |
| `core/data` | Room database (conversations, messages, memories + FTS), search normalisation, DataStore settings |
| `core/security` | Android Keystore encrypted secret store |

The web apps in the repository root (gym PWA, LIFE OS) and
`android-mic-feasibility/` are separate projects and were not changed.
