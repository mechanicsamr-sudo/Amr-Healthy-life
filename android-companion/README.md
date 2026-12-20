# AI Personal Life Companion (Android) – Phase 2

A personal assistant app with a visual character, Egyptian Arabic and English,
built in phases.

- Phase 1 (foundation): architecture, home screen with a character, character
  customization, Arabic RTL / English LTR, text conversation with Claude.
- Phase 2 (voice): talk to the character in Egyptian Arabic or English, spoken
  replies sentence by sentence, interrupt by tap, continuous conversation,
  voice settings. No lip-sync yet.

- APK: [`dist/AiLifeCompanion-phase2-v0.2.0.apk`](dist/AiLifeCompanion-phase2-v0.2.0.apk)
  (SHA-256 `797c892105352e36279feb6daf1d8baa1998a7b3ccec6f973c354fa1db2f6c4e`)
- Architecture and phase plan: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Phase reports (test status, device checklist, permissions, limitations, security, next phase):
  [`docs/PHASE1_REPORT.md`](docs/PHASE1_REPORT.md), [`docs/PHASE2_REPORT.md`](docs/PHASE2_REPORT.md)

**Status:** implemented and build verified, unit tests pass (19/19).
**Not yet tested on an emulator or a physical device.** No feature is marked PASS.

## Install on the phone (S25 Ultra)

1. Copy the APK to the phone (USB, Google Drive or Quick Share), or with a PC:
   `adb install -r dist/AiLifeCompanion-phase2-v0.2.0.apk`
2. Samsung: if installation is blocked, turn off **Settings → Security and privacy →
   Auto Blocker** while installing (turn it back on afterwards), and allow
   "Install unknown apps" for the app you open the APK from.
3. Play Protect may warn about an unknown developer: choose *Install anyway*.
   Permissions: Internet, and Microphone (asked the first time you tap the mic;
   used only while you talk to the character with the app open).

## First run

1. Choose the app language (Arabic by default).
2. Choose a character (female / male) and its name, and your name.
3. Paste your Claude API key, or skip and add it later in Settings.
   Get a key at console.anthropic.com → API Keys. Usage is billed to that
   account; set a spending limit there. The key is stored encrypted on the phone
   only.
4. Optional: Settings → Character → *Choose portrait* to use an image you have
   the right to use.

## Build from source

Requirements: JDK 21, Android SDK with `platforms;android-37.2` and
`build-tools;37.0.0`. Create `local.properties` with `sdk.dir=/path/to/sdk`, then:

```
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`. The debug build is signed
with the committed test key `companion-test.keystore` (test only, never for a
public release) so that new builds install over old ones without losing data.

## Modules

| Module | Purpose |
|---|---|
| `app` | Compose UI, navigation, chat orchestration, settings, export |
| `ai` | Provider interface, Claude streaming provider, system prompt, history |
| `avatar` | Avatar renderer interface and the Phase 1 portrait renderer |
| `voice` | Speech recognition, text-to-speech, sentence streaming for speech |
| `core/data` | Room database (conversations, messages) and DataStore settings |
| `core/security` | Android Keystore encrypted secret store |

The web apps in the repository root (gym PWA, LIFE OS) and
`android-mic-feasibility/` are separate projects and were not changed.
