# Phases 4 and 5 Report: Listening Mode and Tasks (v0.5.0)

Date: 2026-12-20 · APK: `dist/AiLifeCompanion-phase5-v0.5.0.apk`
(SHA-256 `80a407cd2f59192fc4702bddf0a7d0a822f643b40d456b28763cd5f3a0b3f3f4`, 34.5 MB, arm64-v8a only)

## 1. What was added

### Phase 4: Listening mode (continuous audio intelligence)
- **Start only by the user**, from the Dashboard Listening card, after a consent dialog with a required checkbox ("people around me know, or have agreed").
- **Microphone foreground service** with:
  - a persistent notification that says the app is listening;
  - a **Stop** button in the notification and in the app;
  - a time limit per session (1, 2, 4 or 8 hours; default 2).
- **Optional schedule** (days and start/end time). Android 14+ does not allow a microphone service to start from the background, so the schedule posts a **reminder notification**; the user taps it to start. The session stops at the end of the schedule window.
- **Automatic pauses**:
  - during phone and VoIP calls (the app does not record calls);
  - while voice chat or spoken replies are active.
- **Transcription** with the phone's on-device speech recognizer, Arabic (Egypt) or English per session. It tries three paths in order and shows which one is in use:
  1. The app's own audio is fed to the on-device recognizer.
  2. The on-device recognizer opens the microphone itself.
  3. The phone's default recognition service. This path is used only if Settings → Voice allows it, and it may send audio to the provider (for example Google).
- **Conversation segmentation**: a silence gap (2, 3, 5 or 10 minutes; default 3) closes a conversation. Conversations under 12 words are kept but marked "short" and not summarised.
- **Summaries with Claude** (text transcript only, never audio):
  - a title and summary per conversation;
  - memory suggestions (source: recording, with the transcript sentence);
  - task status suggestions.
  Everything goes to the review queue; nothing is confirmed automatically. Auto-summary can be switched off.
- **Timeline screen**:
  - recorded conversations by day;
  - full-text search of transcripts (Arabic and English);
  - expandable transcript;
  - summarise / retry, delete one, delete all.
- **Encrypted storage**: transcripts are in a separate SQLCipher database (`audio.db`). Its 256-bit key is random and stored encrypted with the Android Keystore.
- **Recovery**: after a crash or a killed service, open conversations are closed and summarised the next time the app opens.

### Phase 5: Tasks and commitments
- A **tasks table** with:
  - status: to do, waiting on someone else, done, cancelled;
  - owner (me / a named person), people, project and due date;
  - source (chat or recording), source excerpt and an "Open source" link.
- **Confirmed** commitments, tasks and deadlines in memory become tasks automatically. Existing confirmed records are backfilled once, with no duplicates.
- **Status suggestions**: Claude may propose "this task is done / waiting" only from explicit evidence in a chat or recording. It is shown with the evidence and needs Confirm or Dismiss.
- **Tasks screen**:
  - filters (To do, Waiting, Finished);
  - groups: Overdue, Today, Upcoming, No date;
  - add, edit, mark done, reopen, cancel, delete (with confirmation).
  The Tasks tab shows a badge with the number of pending suggestions.
- The **Dashboard** shows task counts, dated tasks and today's recordings.
- **Chat** knows the active tasks and the last 24 hours of recording summaries. The prompt tells it that it cannot change tasks, did not hear the recordings itself, and has no access to calls, WhatsApp, email or calendar.
- **Export** includes tasks, listening sessions, conversations and full transcripts.

## 2. Status matrix

| Item | Implemented | Build | Unit tests | Simulated | Device |
|---|---|---|---|---|---|
| Consent, foreground service, notification, Stop | Yes | Yes | – | – | **Not run** |
| Time limit, schedule reminder | Yes | Yes | Schedule maths (4) | – | **Not run** |
| Call / voice-chat pause | Yes | Yes | – | – | **Not run** |
| Recognizer paths and fallback | Yes | Yes | Level meter (3) | – | **Not run** |
| Segmentation, summaries, suggestions | Yes | Yes | Extraction rules (4 new) | – | **Not run** |
| Tasks: sync, suggestions, screen | Yes | Yes | Prompt and parsing | Backfill without duplicates | **Not run** |
| Database migration v2 → v3 (keeps 0.3.0 data) | Yes | Yes | – | Yes, Python sqlite against Room's exported schema | **Not run** |
| Transcript search and cascade delete | Yes | Yes | – | Yes (plain sqlite) | **Not run** |
| SQLCipher on the phone | Yes | Yes | – | – | **Not run** |

- Unit tests: 41/41 pass. Lint: 0 errors.
- The APK contains `lib/arm64-v8a/libsqlcipher.so`. There is no API key string in the dex.
- **No feature is marked PASS.** Nothing has run on an emulator or a phone.

## 3. Device test checklist (S25 Ultra)

1. Install over 0.3.0. Conversations, memory and confirmed tasks are still there; old confirmed commitments appear in Tasks.
2. Start listening: the consent dialog appears and Start stays disabled until the box is ticked. The microphone and notification permissions are requested.
3. The notification is visible while listening; Stop in the notification ends the session at once.
4. Speak in Egyptian Arabic for 2–3 minutes. Note the transcription path shown on the card and the transcript quality.
5. Lock the screen for 1 hour, then later for 8 hours (with the limit set to 8 h). Check that transcripts continue and note the battery used.
6. Receive or make a call while listening: the card shows "paused (call)", and nothing from the call appears in the transcript.
7. Use voice chat while listening: listening pauses, then resumes.
8. The session ends at the time limit, and a notification says so.
9. Schedule: set a window starting in 5 minutes. A reminder notification appears, and tapping it opens the start dialog.
10. After 3+ minutes of silence the conversation is closed and summarised. Check the title and summary, the memory suggestions (source = recording) and the task status suggestions.
11. Tasks: add, edit, confirm a suggestion, mark done, reopen, delete.
12. Search transcripts in Arabic and English.
13. Export: the JSON file contains tasks and transcripts.
14. Delete all transcripts (Settings → Listening), then confirm the Timeline is empty.

Please send screenshots or notes for any step that fails.

## 4. Permissions

| Permission | Why |
|---|---|
| INTERNET | Claude API |
| RECORD_AUDIO | Voice chat and listening mode, only after you start them |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE | The visible listening service |
| POST_NOTIFICATIONS | The listening notification, Stop and schedule reminders |
| WAKE_LOCK | Keeps the CPU awake while listening with the screen off |

## 5. Limitations (honest)

- **24/7 listening is not promised.** Long sessions are untested. Samsung battery optimisation may stop the service; set the app to "Unrestricted" battery use for testing. The service is not restarted automatically after it is killed.
- **Phone calls are not recorded.** Listening pauses during calls. Android does not let a normal app record both sides of a call; see Phase 9 for the authorised alternative (importing the phone's own call recordings).
- **No speaker identification.** Summaries never say who said something unless the words name the speaker.
- **One language per session.** Mixed Arabic/English speech is partly lost.
- **The recognizer path depends on the phone.** Path 1 may not be supported by Samsung's or Google's on-device recognizer; the app then falls back. Paths 2 and 3 may play a short beep at each restart and drop a few words between segments.
- **Times are approximate** (when the recognizer returns a segment).
- **The schedule is not re-armed after a reboot** until the app is opened once.
- **Cost**: each summary is one Claude request (about one request per 60,000 characters of transcript). Auto-summary can be switched off.
- **Key loss**: if the Keystore key is lost (for example after clearing app data), the encrypted transcripts cannot be read and are deleted.
- **Cloud speech-to-text** (better Arabic, speaker separation, but audio leaves the phone and costs per hour) is not built. It needs your decision after a price comparison.

## 6. Security

- Listening never starts without your action and consent, and is always visible in the notification.
- No covert recording, no call capture, no accessibility-service tricks.
- Audio is not stored; only text transcripts are kept, encrypted.
- Claude receives transcript text only for summaries, and no suggestion is confirmed without you.
- No API key in the APK. Your key stays encrypted on the phone.

## 7. Next phase

**Phase 6: Morning briefing and end-of-day report**
- Scheduled at times you choose.
- Built from tasks, deadlines, memory and recording summaries, with links to the sources.
