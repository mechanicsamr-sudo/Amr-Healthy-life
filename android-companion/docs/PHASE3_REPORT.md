# Phase 3 Report – Personal Memory (Product Direction V2)

**App**
- `com.amr.companion`, version 0.3.0-phase3 (versionCode 4).
- Display name: "AI Life Intelligence" (Arabic: "ذكاء الحياة").

**APK**
- File: `dist/AiLifeCompanion-phase3-v0.3.0.apk`.
- Debug build, 31 MB.
- SHA-256 `561ad1f9528b942d03c5d4fe1ae1ccfc40c091911a6a25ae5e3c5207f7072efa`.
- It installs over 0.2.0 with the same test signing key, and its database migration is meant to keep existing conversations.

**Date:** 2026-12-20.

The product direction and roadmap are in [`PRODUCT_DIRECTION_V2.md`](PRODUCT_DIRECTION_V2.md).

## 1. What changed

### 1.1 Virtual character removed

- **Removed:** the `:avatar` module, the portrait and placeholder bust, character gender and name, the portrait picker, and the character onboarding step.
- **Upgrade clean-up:**
  - The portrait file saved by older versions is deleted on start.
  - Old character settings are cleared on the next settings save.
- **What replaces it:** a plain status chip (Ready / Listening / Thinking / Speaking / Stopped / Error).
- **Assistant behaviour:** the system prompt now describes a neutral life-intelligence assistant, not a character.
- **Still available:** tone, style, reply language and length, under Settings → Assistant.

### 1.2 New navigation (conventional app, Arabic RTL / English LTR, dark and light)

**Bottom bar**
- **Dashboard**
- **Chat**
- **Memory**: badge with the count waiting for review.
- **Tasks**
- **More**

**More**

| Section | Status |
|---|---|
| Conversations | Working |
| Projects | Working |
| Integrations | Working: an honest status page for each source |
| Settings | Working |
| Daily Timeline | Placeholder, Phase 4 |
| Morning Briefing | Placeholder, Phase 6 |
| Daily Reports | Placeholder, Phase 6 |
| Insights | Placeholder, Phase 10 |

Each placeholder screen shows its planned phase. None of them pretends to work.

### 1.3 Personal memory

| Part | How it works |
|---|---|
| Storage | Room table `memories` (DB v1 → v2 by `AutoMigration`). Each record has 17 fields; see the field list below. |
| Search | FTS4 index on a normalised text column. Arabic and English, with these normalisations: <br>• Arabic letter forms unified (أ/إ/آ→ا, ة→ه, ى→ي). <br>• Diacritics and tatweel removed. <br>• The article and attached prefixes stripped (ال، وال، بال، فال، كال، لل). <br>• Prefix matching, so "طلمبات" finds "الطلمبات". |
| Suggestions | After a completed reply (switchable in Settings), or from the Chat button, Claude reads the **new** messages plus 4 earlier ones for context. It returns structured JSON validated against a schema (Claude structured outputs). <br>Rules sent to Claude: <br>• Extract only what was said. <br>• Quote the source sentence and give its message id. <br>• Mark each record *stated* or *inferred*, with a confidence. <br>• Return nothing if nothing is worth keeping. <br>The app then checks the reply again: <br>• Unknown categories, unknown message ids, bad dates and duplicates are dropped. <br>Results are saved only as **suggested**. A cursor per conversation ensures each message is processed once. It moves forward only on success. |
| Review | Memory → *To review*. Each card shows: <br>• Category. <br>• "You said this" or "Inferred · NN%". <br>• People, project and due date. <br>• Source: the conversation name and date, or "added by you", or "source conversation deleted". <br>• The quoted sentence. <br>Actions: **Confirm**, **Edit**, **Reject**, or **Confirm all**. |
| Edit / add | Edit content, category, people, project and due date (yyyy-MM-dd, validated). Saving marks the record *stated* and *confirmed*, because you wrote or checked it. Use **+** to add a record by hand. |
| Use in chat | Only **confirmed** records go to Claude. Each request includes at most 6,000 characters of memory, chosen from: <br>• Records matching the message. <br>• Records due within 7 days. <br>• The 8 most recent records. <br>Each record carries its date, category and whether it is inferred. Claude is told to say when something is not in memory, and to name inferred items as inferred. |
| Tasks | Confirmed commitments, tasks and deadlines, grouped Overdue / Upcoming / No date, with their sources. Full task tracking comes in Phase 5. |
| Projects | Projects named in memory, with record counts. Tap a project to filter Memory. |
| Delete / export | Delete one record (confirmed records ask first), or all memory (Settings → Memory). Deleting a conversation keeps its memories, marked "source deleted". The JSON export now includes memory. |

**Memory record fields:** category, content, people, project, due date, stated/inferred, confidence, suggested/confirmed, source type, source conversation and message, quoted excerpt, dates.

## 2. Verification status

There is still no emulator or phone in the build environment (no KVM). Robolectric cannot download its runtime through the network policy. The new screens therefore have **not been seen running**: compiling them proves only that the code is valid.

| Item | Implemented | Build verified | Tested here | Physical device |
|---|---|---|---|---|
| Avatar fully removed | ✅ | ✅ (`grep` finds no avatar code; module deleted) | – | ⏳ |
| New navigation and screens | ✅ | ✅ | ❌ (no UI test possible here) | ⏳ |
| DB migration v1 → v2 keeps conversations | ✅ | ✅ schema exported | ✅ The generated migration SQL was run on a v1 SQLite copy: <br>• The data was kept. <br>• The FTS index stayed in sync on insert, update and delete. <br>This ran on desktop SQLite, not on Android. | ⏳ |
| Arabic / English search normalisation | ✅ | ✅ | ✅ 3 unit tests + the SQLite check above | ⏳ |
| Extraction prompt, schema, result validation | ✅ | ✅ | ✅ 6 unit tests | ⏳ (needs a real Claude reply) |
| Memory in the chat prompt | ✅ | ✅ | ✅ 4 prompt tests | ⏳ |
| Review / edit / add / delete / export | ✅ | ✅ | – | ⏳ |

**Totals**
- Unit tests: **29/29 pass**. By module: ai 15, voice 8, data 3, app 3.
- Lint: 0 errors, 2 warnings (an older usage string; a KTX suggestion).
- APK permissions: `INTERNET`, `RECORD_AUDIO`, plus the standard non-exported-receiver permission that AndroidX adds automatically.
- No `sk-ant-` key in the dex.

No feature is labelled PASS. Please run the checklist below on the S25 Ultra.

## 3. Device checklist (M1–M12)

| # | Step | Expected |
|---|---|---|
| M1 | Install 0.3.0 over 0.2.0 | Installs. The old conversations are still under More → Conversations. The character no longer appears anywhere. |
| M2 | Open in Arabic, then switch to English (Settings → App) | Layout changes RTL ↔ LTR. Every screen has translated text. |
| M3 | In Chat, say or type, for example: "اتفقت مع م. أحمد إننا نسلم مخططات الطلمبات يوم 28 ديسمبر لمشروع مراسي" | The reply streams. Shortly after, the banner says that memories were suggested. |
| M4 | Memory → To review | You see a record such as a commitment, with: <br>• People: أحمد. <br>• Project: مراسي. <br>• Due date: 2026-12-28. <br>• The quoted sentence and the source chat. <br>Nothing invented. |
| M5 | Confirm one, edit one, reject one | Each action works, and the badge count goes down. |
| M6 | Search "طلمبات" and "مراسي" | The record is found, without the article. |
| M7 | New chat: "إيه اللي اتفقت عليه مع أحمد؟" | The answer uses the confirmed record. If you ask about something not stored, it says it is not in memory. |
| M8 | Tasks tab | The commitment is listed under Upcoming, with its date. |
| M9 | More → Projects → مراسي | Memory opens, filtered to that project. |
| M10 | Delete the source conversation | The memory stays, marked "source conversation deleted". |
| M11 | Settings → Memory: turn auto-suggest off; chat; then use the Chat button | Off: no automatic request. The button still suggests. |
| M12 | Settings → Export | The JSON file contains `conversations` and `memories`. |

Please also re-run the Phase 2 voice checks V1–V14 that you have not tried yet.

## 4. Permissions

There are no new permissions. Internet is used for Claude. The microphone is used only while "Listening" is shown, and is asked for on first use.

## 5. Known limitations

- **Cost:**
  - Every automatic memory suggestion is an extra Claude request on your key.
  - Effort is low, with up to 8,000 output tokens. The usage panel counts chat replies only; check the Anthropic console for full billing.
  - You can switch auto-suggest off.
- **Arabic search:**
  - The normaliser handles letter forms, diacritics and prefixes, but it does not do full stemming.
  - So plurals and verb forms are matched only when they share a prefix with the stored word: for example, "طلمبة" does not find "طلمبات".
- **Quality:** suggestions depend on Claude. That is why nothing becomes confirmed memory without your approval.
- **Local data:** the database is not yet encrypted (SQLCipher is planned with transcripts, Phase 4 or 11). It is protected by the app sandbox and the phone's encryption. App backups stay disabled.
- **Migration:** checked with SQLite on a desktop, not yet on the phone (step M1).
- **Visual check:** the screens have not been seen running here (no emulator).

## 6. Security notes

- The API key stays in Android Keystore. It is not in the APK, logs or export.
- Memory text is sent to Anthropic only:
  - inside the chat request, as confirmed records;
  - for extraction, as recent messages.
- The memory block in the system prompt is marked as data. Claude is told to treat it as notes, not as instructions.
- Records keep their source and quoted excerpt, so every stored item can be traced and corrected.

## 7. Next phase

The next phase is **Phase 4, Continuous audio intelligence**. It needs your decision on the speech-to-text engine for long audio first:

**Option A: on-device Whisper-class model**
- Audio stays on the phone.
- No speaker separation.
- Uses battery and CPU.
- Egyptian Arabic accuracy must be tested.

**Option B: cloud speech-to-text with Arabic and speaker separation**
- Better for meetings.
- Cost per audio hour.
- Audio leaves the phone.

Prices will be checked and compared before you choose. None are quoted here.
