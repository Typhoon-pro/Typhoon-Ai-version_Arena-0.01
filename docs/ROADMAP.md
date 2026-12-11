# Roadmap

What ships today, what is deliberately deferred, and why.

---

## Shipped (v1.0.0)

* Chat + voice conversation with a tool-calling loop
* 25 built-in tools across time, device, web, vision and communication
* Offline skills: timers, alarms, reminders, notes, maths, conversions, device status
* Encrypted local storage (SQLCipher + Keystore), biometric/PIN lock, audit log
* Consent system with 9 capability gates
* QR scanning, OCR, PDF/text reading — all on-device
* On-device translation (ML Kit)
* Optional background wake word, off by default
* Weekly update check that never auto-installs
* 5 languages (en, sw, fr, es, hi, ar partially translated)

---

## Next (v1.1) — depth, not breadth

| Item | Why it matters | Notes |
|---|---|---|
| **Streaming responses** | Voice feels immediate; users interrupt less | Gemini `streamGenerateContent` + a `Flow<String>` on `AiEngine` |
| **Conversation search** | People ask "what did we decide about X?" | FTS5 table inside the encrypted DB |
| **Barge-in** | Speaking should stop the moment the user talks | VAD on `AudioRecord` + `SpeechOutput.stop()` |
| **Reminder snooze** | Notification actions are expected | `NotificationCompat` action → `AlarmManager` |
| **Note editing UI** | Create is done; edit/delete is partial | Compose text field over `NoteDao.update` |
| **Wake-word model** | Levenshtein on STT is honest but wasteful | Porcupine/openWakeWord behind `ALWAYS_LISTEN`, still opt-in |
| **PIN entry screen** | `setPin` exists; there is no UI to enter a custom PIN | Small screen in Settings |

---

## Later (v1.2+) — capability expansions

| Item | Assessment |
|---|---|
| **Local LLM backend** (`LOCAL_LLM`) | MediaPipe LLM Inference or llama.cpp with a 1–2 B model. The `Backend` enum already reserves the slot and `AiBackendClient` is the seam. Blocked on APK size and device RAM tiers. |
| **Multi-step agentic tasks** | "Find a restaurant and book it" needs cross-tool planning plus a stricter confirmation model. Do not ship without an undo path. |
| **Calendar two-way sync** | WorkManager + `CalendarContract` observer. |
| **File management** (move/copy/rename) | SAF `DocumentsContract`; read-only today by design. |
| **Vision understanding** | "What is this?" needs a multimodal model. Endpoint is defined (`GeminiClient` inline image part) but the UI and consent copy need work. |
| **Wear OS companion** | Voice-only tile + orb. |
| **Widget** | Glance: one-tap voice + next reminder. |

---

## Explicit non-goals

These are refused, not deferred:

* **Root or system-level automation.** No `su`, no accessibility-service UI
  scraping to "click" for the user, no hidden privileged APIs.
* **Background location.** Weather uses a city you name; there is no tracker.
* **Reading other apps' private data.** Only Notification Access, which the user
  enables and can revoke, and only the in-memory buffer.
* **Auto-installing updates.** The user taps through to the release.
* **Advertising or data monetisation of any kind.**
* **Personality that flatters.** Typhoon should disagree when the user is wrong.

---

## How items move up

An item graduates when it has:

1. a consent story (what it can touch, and how to revoke),
2. an offline fallback or an honest "needs connection" message,
3. tests for the failure paths, not just the happy path,
4. documentation in `TOOLS.md` / `SECURITY.md`.
