# AI Personal Life Companion – Architecture and Implementation Plan (Phases 1–2, historical)

> **Superseded.** Product Direction V2 removed the virtual character and replaced this plan.
> The current architecture and roadmap are in [`PRODUCT_DIRECTION_V2.md`](PRODUCT_DIRECTION_V2.md)
> (sections 5–7). This file is kept as the record of Phases 1–2; the `:avatar` module it
> describes has been deleted.

Status date: 2026-12-20. Current phase: **Phase 2 – Voice companion** (Phase 1 delivered).

## 1. Repository state found before this work

| Item | Finding |
|---|---|
| Repository | `mechanicsamr-sudo/amr-healthy-life`, working branch `claude/great-franklin-a9mgbh` |
| Main project | Next.js web app (gym-program PWA, `src/`, deployed to GitHub Pages from `main` by `.github/workflows/deploy-pages.yml`). **Not modified.** |
| LIFE OS ("My Day" source) | Single-file web app at `public/life-os/` (tasks, goals, habits, weights, notes, projects, appointments, "arrange my day", morning brief, data transfer). Data in the browser's `localStorage` (`lifeos.*` keys). **Not modified.** Planned as an import source in Phase 4. |
| Microphone feasibility | `android-mic-feasibility/` (Kotlin, foreground microphone service). Built and documented; device results so far as reported by the user: ~34 s of audio flowing with the screen locked on the S25 Ultra. This is preliminary; the 1 h / 8 h, call and restart scenarios are still untested. **Not modified.** |
| Other remote branches | `ccr-*`, `feature/visual-upgrade`, `claude/gym-program-app-rcnfci`: web app history and an MEP Intelligence Hub (Supabase). No Android code. Not touched. |
| Existing Android companion code | None. The companion is a new project in `android-companion/`. |

Branch note: this session may only push to `claude/great-franklin-a9mgbh`, so the
companion lives in its own folder on that branch instead of a new branch. It
shares no build files with the web app or the feasibility app.

## 2. Architecture

```
┌──────────────────────────── :app (Compose UI) ─────────────────────────────┐
│ Onboarding · Home (character) · Chat · My Day* · Memory* · Insights* · Settings │
│ MainViewModel ── ChatController (turn orchestration, avatar state)        │
└──────┬───────────────┬──────────────────┬───────────────────┬─────────────┘
       │               │                  │                   │
  :avatar          :ai               :core:data          :core:security
  AvatarRenderer   AiProvider        Room (conversations,  SecretStore
  AvatarState      ClaudeProvider    messages)             (Android Keystore
  PortraitAvatar   PromptBuilder     DataStore (settings,  AES-256-GCM)
  Renderer         ConversationHistory character profile)
                         │
                         ▼  HTTPS (official Anthropic Java SDK, user's own key)
                   Anthropic Messages API (streaming)
```
`*` = honest placeholder screens for later phases.

### Module responsibilities

| Module | Phase 1 contents | Grows into |
|---|---|---|
| `:app` | Activity, navigation, theme, screens, `ChatController`, export | Feature screens per phase |
| `:avatar` | `AvatarRenderer` interface with declared capabilities; `PortraitAvatarRenderer` (still portrait or placeholder bust, breathing, head sway, 7 state rings) | Talking-head engine (streaming avatar service or video/viseme loops) behind the same interface |
| `:ai` | `AiProvider` interface, `ClaudeProvider` (streaming, refusal fallback, typed errors), `PromptBuilder` (persona + honesty rules), `ConversationHistory` (valid, trimmed history) | Memory retrieval, task extraction (tool use), backend provider |
| `:core:data` | Room DB v1 (`conversations`, `messages` with token usage), DataStore settings and `CharacterProfile` | Memory, people, tasks, goals tables with migrations |
| `:core:security` | `SecretStore` (Keystore-backed) | App lock (BiometricPrompt), DB encryption |
| `:voice` (Phase 2) | `SpeechInput` (SpeechRecognizer, on-device first), `SpeechOutput` (TextToSpeech queue, audio focus, word pulses, subtitles), `SentenceChunker` / `TtsText` / `Script` | Continuous listening service (Phase 5, reusing the feasibility app), cloud STT/TTS behind the same classes if chosen |
| *(later)* `:integrations:*` | – | WhatsApp (notifications/import/share), email, calendar |

### Key design rules

1. **Character ≠ memory.** `CharacterProfile` lives in settings; conversations
   and memory belong to the user. Switching gender, portrait, name or style never
   touches the database (verified by design: no foreign key from data to character).
2. **Provider independence.** Screens and storage use `AiProvider`, never the SDK.
   A backend proxy or another provider replaces `ClaudeProvider` only.
3. **No secrets in the APK.** The user types their own key; it is encrypted with
   a non-exportable Keystore key. A backend replaces this before any wider release.
4. **Honesty in prompts.** The system prompt states what the assistant cannot know
   yet (no long-term memory, no integrations) and forbids invented memories,
   prices, code clauses and completed tasks.
5. **Honesty in the UI.** The avatar engine declares its capabilities: the
   Phase 1 renderer declares neither blinking nor lip-sync, and the UI does not
   claim them. Unbuilt sections say which phase delivers them.

### Voice turn (Phase 2)

```
mic tap → VoiceController ─ SpeechInput (on-device → phone service fallback)
              │ partial transcript → UI, rms → avatar LISTENING
              ▼ final text
        ChatController.send(spoken = true) → prompt in "voice" style
              │ streamed text ─ SentenceChunker ─ TtsText ─ SpeechOutput (Arabic/English voice per sentence)
              │ SpeechOutput.speaking/level → avatar SPEAKING, caption → subtitles
              ▼ reply text saved; after audio ends → hands-free? listen again
Stop / mic tap / character tap → SpeechOutput.stop() + cancel request (immediate)
```

## 3. Phase plan

| Phase | Scope | Main dependencies / decisions |
|---|---|---|
| 1 Foundation (delivered) | Architecture, home with character, character selection and customization, Arabic RTL / English LTR, dark/light, text conversation with streaming, stop, history, export/delete | Claude key entered by user |
| **2 Voice companion (this delivery)** | Speech-to-text (Egyptian Arabic + English), TTS voices, barge-in, voice activity detection, real LISTENING/SPEAKING states, lip-sync assessment | Choose STT/TTS (on-device vs cloud); quote avatar options |
| 3 Personal memory | Memory records (ID, category, content, time, source, people, project, confidence, confirmation status, retention), approval flow, search, edit, delete, retrieval into prompts | Retention rules; local encryption of DB |
| 4 Life management | Tasks with statuses, commitment extraction with confirmation, reminders (WorkManager + notifications), daily/weekly reports, conflicts, LIFE OS import | Notification policy |
| 5 Continuous assistant | Foreground microphone service (from feasibility app), lock-screen and background rules, optional floating companion (overlay permission), reliability plan 1 h / 8 h / calls / kills | Physical-device test results |
| 6 Integrations | WhatsApp via notification access, exported-chat import, share sheet; email and calendar via OAuth; documents | Backend for OAuth tokens |
| 7 Intelligence and polish | Cross-category reasoning, insights, proactive suggestions, advanced avatar, security review, performance | Backend, cost model |

Before any wider distribution: a backend (auth, key custody, usage limits,
scheduled jobs) must replace the on-device key.
