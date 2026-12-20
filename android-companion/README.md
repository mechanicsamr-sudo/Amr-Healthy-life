# AI Personal Life Companion (Android) – Phase 1

A personal assistant app with a visual character, Egyptian Arabic and English,
built in phases. Phase 1 delivers the foundation: architecture, home screen with
a character, character customization, Arabic RTL / English LTR, and text
conversation with Claude.

- APK: [`dist/AiLifeCompanion-phase1-v0.1.0.apk`](dist/AiLifeCompanion-phase1-v0.1.0.apk)
  (SHA-256 `bce1084dd52a7e12be6f378ba230bfacd51cd729312b36c9cad5fa64ab67302f`)
- Architecture and phase plan: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Test status, permissions, limitations, security, next phase: [`docs/PHASE1_REPORT.md`](docs/PHASE1_REPORT.md)

**Status:** implemented and build verified, unit tests pass (10/10).
**Not yet tested on an emulator or a physical device.** No feature is marked PASS.

## Install on the phone (S25 Ultra)

1. Copy the APK to the phone (USB, Google Drive or Quick Share), or with a PC:
   `adb install -r dist/AiLifeCompanion-phase1-v0.1.0.apk`
2. Samsung: if installation is blocked, turn off **Settings → Security and privacy →
   Auto Blocker** while installing (turn it back on afterwards), and allow
   "Install unknown apps" for the app you open the APK from.
3. Play Protect may warn about an unknown developer: choose *Install anyway*.
   The app's only permission is Internet.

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
| `core/data` | Room database (conversations, messages) and DataStore settings |
| `core/security` | Android Keystore encrypted secret store |

The web apps in the repository root (gym PWA, LIFE OS) and
`android-mic-feasibility/` are separate projects and were not changed.
