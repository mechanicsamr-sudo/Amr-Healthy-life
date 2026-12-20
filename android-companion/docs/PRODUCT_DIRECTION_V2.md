# Product Direction V2: AI Life Intelligence

Assessment date: 2026-12-20. This document replaces every avatar and virtual-character requirement in the earlier plan.

## 1. Current repository status (verified, not taken from chat history)

| Item | Verified state |
|---|---|
| Branch | `claude/great-franklin-a9mgbh`. Working tree clean before this change. |
| Recent commits | `4e22e08` Phase 2 voice · `2a8534a` onboarding keyboard fix · `173d8ab` Phase 1 foundation · `b480186` microphone feasibility app. Earlier commits are the web apps. |
| Android app | `android-companion/`, 6 Gradle modules: `app`, `ai`, `voice`, `avatar`, `core:data`, `core:security`. 36 Kotlin source files. |
| Database | Room v1: `conversations` and `messages` only. **There is no memory table**, so **Phase 3 has not been started.** |
| Tests | 19 JVM unit tests, all passing: <br>• conversation history (5) <br>• prompt builder (3) <br>• speech text (8) <br>• cost (3) <br>Lint: 0 errors. |
| Device testing | **None reported yet.** The user's screenshot of 0.1.0 shows it installs and opens in Arabic RTL. No checklist results have been received for Phase 1 or Phase 2. |
| Separate projects | `android-mic-feasibility/` (foreground mic service test app), LIFE OS web app (`public/life-os/`), Next.js gym app. **Not touched.** |

## 2. Phase status

| Phase (old plan) | Code | Verified on device |
|---|---|---|
| 1 Foundation | Implemented + build verified | Installs and opens. Feature checklist not run. |
| 2 Voice | Implemented + build verified | Not run |
| 3 Personal memory | **Not started** at assessment time. Implemented afterwards in 0.3.0: see [`PHASE3_REPORT.md`](PHASE3_REPORT.md). | – |
| 4 Continuous audio intelligence | Implemented in 0.5.0 (with Phase 5): see [`PHASE4_5_REPORT.md`](PHASE4_5_REPORT.md) | Not run |
| 5 Tasks and commitments | Implemented in 0.5.0: see [`PHASE4_5_REPORT.md`](PHASE4_5_REPORT.md) | Not run |
| 6–11 | Not started | – |

## 3. Existing working features (build verified) that are kept

| Area | Kept features |
|---|---|
| Chat | Text chat with Claude: streaming, Stop, Retry, typed error messages, conversation history |
| Language and look | Arabic RTL / English LTR per-app language, dark/light theme |
| Voice | Voice input (on-device first), spoken replies sentence by sentence, interrupt by tap, continuous voice conversation, voice settings |
| Security | API key encrypted with Android Keystore; no backups |
| Data | Export to JSON and delete all; token usage and cost estimate |

## 4. Removed from the product and roadmap

| Removed | What happens to it |
|---|---|
| Character choice (female/male), portrait, character name, placeholder bust | Removed from UI, settings and onboarding. The saved portrait file is deleted on upgrade. |
| `:avatar` module (animated portrait renderer, avatar states) | Module deleted. The status chip (Listening / Thinking / Speaking…) stays as a plain text indicator. |
| Lip-sync, blinking, facial expressions, talking-head services, 3D, floating character | Dropped from the roadmap. No evaluation work will be done. |
| "Persona" as the main interface | Replaced by a conventional dashboard. The assistant is "the assistant", with tone, style, length and reply-language preferences. |

## 5. Updated architecture

```
app (Compose, conventional UI)
 ├─ Dashboard · Chat · Memory · Tasks · More (Timeline, Conversations, Projects,
 │   Morning briefing, Daily reports, Insights, Integrations, Settings)
 ├─ ChatController ── retrieves confirmed memory into the prompt
 ├─ MemoryService ── suggests memory records from conversations (Claude structured output)
 └─ VoiceController (voice chat)
ai          AiProvider/ClaudeProvider (streaming + JSON-schema output), PromptBuilder,
            MemoryExtraction (schema, prompt, parser), MemoryQuery (search terms)
voice       SpeechInput / SpeechOutput / sentence streaming
core:data   Room v2: conversations, messages, memories (+ FTS4 full-text index); DataStore settings
core:security  Keystore secret store
(later)     audio (continuous listening service, segmentation, transcription pipeline),
            ingest (WhatsApp notifications/exports/share, call-recording import),
            scheduler (WorkManager: briefing, report, follow-ups), backend (OAuth, heavy jobs)
```

**Single memory model.** Every source writes the same `memories` record. Fields:
- timestamp
- source type and reference
- excerpt
- people
- project
- category
- content (the extracted fact)
- due date
- basis (stated or inferred)
- confidence
- confirmation status

Later sources (audio, calls, WhatsApp, email) add new source types, not new memory systems.

## 6. Updated roadmap (in the requested priority order)

| # | Phase | Main content | Key dependency |
|---|---|---|---|
| 3 | **Personal memory (delivered in 0.3.0, awaiting device test)** | Memory DB with full-text search. Claude suggests records with source, people, project, due date, basis and confidence; the user confirms or edits. Confirmed memory is used in chat. Memory, Projects and Tasks views. Export and delete. | None beyond the Claude key |
| 4 | **Continuous audio intelligence (delivered in 0.5.0, awaiting device test)** | Listening mode as a microphone foreground service: notification, Stop, schedules, consent reminder. The service code comes from the feasibility app. Segmentation, transcription, summaries, extraction into memory, searchable transcripts. | **Speech-to-text engine for long audio.** Android's SpeechRecognizer is built for short commands, and the Claude API does not accept audio. Options: an on-device Whisper-class model (no diarization, phone CPU and battery) or a cloud STT with Arabic and diarization (cost per audio hour, audio leaves the phone). Needs your decision after a price comparison. Long-duration device tests are required. |
| 5 | **Tasks and commitments (delivered in 0.5.0, awaiting device test)** | Task records with status, owner, due date and source; extraction from conversations; status confirmation | Phase 3 data |
| 6 | Morning briefing and end-of-day report | WorkManager at user-chosen times, notifications, reports linked to sources | Notification permission |
| 7 | Proactive follow-ups | Rules for overdue and waiting items, no duplicates, quiet hours | Phases 5–6 |
| 8 | WhatsApp, email, calendar and documents | **WhatsApp:** notification access (only messages shown in notifications from when access is granted), exported chat import (.txt and media), share sheet, voice-note transcription. Every record shows its source and coverage. Drafts only, never auto-send. **Email and calendar:** OAuth sign-in, read-only first; no email sent without approval. **Documents:** files shared into the app. | Personal WhatsApp has **no API** for history. WhatsApp Business Platform covers business numbers only. Email/calendar need OAuth (see section 7). |
| 9 | Phone calls | Call detection and microphone-side capture (user's own voice; the remote voice only on speakerphone, with consent). **Import of recordings made by the phone's own call recorder:** Samsung's Phone app records both sides where the law and region allow it, and those files can be shared into the app and transcribed. VoIP: no API to capture WhatsApp/Teams call audio. | Android blocks the `VOICE_CALL` and `VOICE_DOWNLINK` audio sources for normal apps (they need the system-only `CAPTURE_AUDIO_OUTPUT`). Recording law in Egypt needs your legal check. |
| 10 | Cross-source relationships | People/project/issue linking with evidence links. No link without evidence. | Phases 4–9 data |
| 11 | Security, reliability, device tests | DB encryption (SQLCipher), app lock, backend for OAuth (email/calendar), 1 h / 8 h listening tests, battery | Backend hosting decision |

## 7. Technical limitations and external dependencies

- **Claude API key** (user's own). Every chat and every memory suggestion is a billed request.
- **No audio input to Claude.** Interim decision in 0.5.0: the phone's on-device speech recognizer (free; audio stays on the phone; no speaker separation). It sits behind its own class so a cloud STT engine can be added after a price and quality comparison; that choice is still yours.
- **Background microphone.** Allowed only as a visible foreground service started by the user. Android 15+ forbids starting it from boot. Samsung battery optimisation can stop it. 24/7 operation is **not** promised until long tests pass. Earlier result: ~34 s of audio flowing with the screen locked, which is preliminary.
- **Both sides of a phone call** cannot be captured by a normal app. The authorised route is the phone's own call recorder, then import.
- **WhatsApp:** only notifications (from now on), exports chosen by the user, and shares. No complete history, no database access.
- **Email and calendar** need OAuth. Gmail read scopes are "restricted" and need Google verification for distribution. For personal use, an unverified test app is limited to listed test users.
- **Database encryption.** Since 0.5.0, transcripts are in a separate SQLCipher database (`audio.db`) whose key is protected by the Android Keystore. The main database (chats, memory, tasks) is still protected only by app sandboxing and device encryption; full encryption remains in Phase 11.
- **No emulator or device in the build environment.** Device behaviour is verified only by your checklist results.
