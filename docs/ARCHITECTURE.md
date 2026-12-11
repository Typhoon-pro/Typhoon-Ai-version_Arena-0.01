# Architecture

Typhoon is a single-module Android app organised in vertical feature slices over a
shared core. This document explains *why* it is shaped this way, not just what
each file does.

---

## 1. The layers

| Layer | Package | Rule |
|---|---|---|
| Presentation | `ui/`, `features/*/` | Compose only. No Android data access outside ViewModels. |
| Orchestration | `ai/` | Decides *which* intelligence layer answers. Knows no UI. |
| Capability | `tools/`, `vision/`, `voice/` | Small, single-purpose classes. May touch Android APIs. |
| Data | `data/` | Repositories over Room + DataStore. Single source of truth. |
| Platform | `security/`, `plugin/`, `work/`, `di/` | Cross-cutting contracts. |

Dependencies point **inward**: `features → ai → plugin → data → security`.
A repository never imports a ViewModel; a tool never imports Compose.

---

## 2. The turn lifecycle

One user utterance takes this path:

```
VoiceScreen/ChatScreen
   │  ViewModel.send(text)
   ▼
ChatViewModel ──persists user message──▶ ConversationRepository
   │
   ▼
AiEngine.respond(text, conversationId)
   │
   ├─(1)─ SkillRouter.match(text)
   │        ├─ timer / alarm / reminder / note
   │        ├─ conversion / calculation / time / device
   │        └─ VoiceCommandRouter → ToolManager (open app, call, sms, media…)
   │      match found → execute → return Reply(handledLocally = true)
   │
   ├─(2)─ cloud allowed?  (not offline-only  ∧  online  ∧  consent  ∧  key)
   │        └─ cloudLoop():
   │             build system prompt (personality + memory + locale)
   │             model.complete(history, tools)
   │                → Text      → done
   │                → Calls(n)  → ToolManager.execute() each → append
   │                              functionResponse turns → loop (max 5)
   │
   └─(3)─ OfflineBackend.complete()  → honest, capability-scoped answer
   │
   ▼
Reply(text, speech, handledLocally, toolUsed)
   │
   ├── persisted as assistant message
   └── SpeechOutput.speak(speech) when TTS is enabled
```

### Why local skills run before the model

Three reasons, in order of importance:

1. **Privacy** — "set a timer for 10 minutes" contains no information worth
   uploading.
2. **Latency** — a local timer is ~30 ms; a model round-trip is 400–2000 ms.
3. **Reliability** — the model is not required for the app's most-used features,
   so a provider outage degrades rather than breaks the assistant.

The router is conservative by design: tests assert it does *not* claim open-ended
questions (see `SkillRouterTest.does not hijack open-ended conversation`).

---

## 3. The tool contract

`TyphoonTool` is the extension point:

```kotlin
interface TyphoonTool {
    val name: String                  // stable machine name
    val description: String           // what the model reads
    val parameters: JsonObject        // JSON Schema
    val capabilities: Set<ToolCapability>   // drives consent checks
    val runsOffline: Boolean
    val sideEffecting: Boolean
    suspend fun execute(args: Args): ToolOutcome
}
```

`ToolManager` supplies four guarantees around every call:

| Guarantee | Implementation |
|---|---|
| Consent | `consentSatisfied()` maps `ToolCapability` → `ConsentManager.Capability` |
| Timeout | `withTimeoutOrNull(20s)` |
| Isolation | `runCatching` — one failure cannot break the loop |
| Shape | `Args.of(json)` tolerates missing/mistyped fields and returns null |

`ToolOutcome` carries three views of the same result:

* `speech` — short, plain, TTS-safe (no markdown),
* `display` — richer text for the bubble,
* `data` — machine fields returned to the model as `functionResponse`.

This separation is why spoken replies never say "asterisk asterisk".

---

## 4. Voice pipeline

```
Mic ──▶ SpeechRecognizer (platform)
          │ partial → StateFlow<String>  (drives live transcript)
          │ rms     → Event.Rms(0..1)   (drives waveform + orb energy)
          └ final   → Event.Final(text)
                        ▼
                  VoiceViewModel.handleTranscript
                        ▼
                  AiEngine.respond
                        ▼
                  SpeechOutput.speak   ──▶ TTS engine
                        │ UtteranceProgressListener
                        └ onDone → (auto-listen) → restart recogniser
```

**Why the platform recogniser?** It is free, offline-capable on most devices,
battery-efficient and requires no model download. A cloud STT backend could slot
in behind the same `SpeechRecognizerManager` event contract.

**Wake word.** `WakeWordService` runs as a `microphone` foreground service, opens
short recognition windows, and fuzzy-matches the transcript (Levenshtein ≤ 2 on
"typhoon"). It is **off by default**, requires the `ALWAYS_LISTEN` consent, and
stops itself when consent is missing. This is deliberately weaker than a dedicated
hotword model but it is honest about battery cost and never ships a hidden DSP
pipeline.

---

## 5. Data model

```
conversations ─1:N─ messages
memories      (content, category, source, confidence, lastUsedAt)
notes         (title, body, tags)
reminders     (title, triggerAt, repeatRule, isDone)
audit_log     (action, redacted detail, timestamp)
```

All tables live in one SQLCipher-encrypted database. The passphrase is a 32-byte
random value created on first launch and stored in the Keystore-backed
`SecureKeyStore`; losing it makes the file unrecoverable by design.

`MemoryRepository.retrieve()` is the only path memory takes into a prompt. It
scores facts by token overlap (+0.5 for `profile`), touches `lastUsedAt` so the
dashboard can show what actually influenced answers, and returns nothing when
consent is off.

---

## 6. Concurrency

* ViewModels use `viewModelScope`; `uiState` is a `StateFlow` with
  `WhileSubscribed(5_000)` so it survives rotation without work on stop.
* `AiEngine.progress` is a `StateFlow` for the "Thinking / Using tool" pill.
* Network and file I/O run on `Dispatchers.IO`; ML Kit and bitmap work on
  `Dispatchers.Default`.
* `Timers` is a process-scoped singleton with a `SupervisorJob` — a cancelled
  timer cannot kill the scope.
* The chat turn holds a `Job` that is cancelled in `onCleared()`.

---

## 7. Error philosophy

Every failure has a *sentence* attached, because a stack trace is not a reply:

| Failure | What the user sees |
|---|---|
| No API key | "No API key configured. Add one in Settings → AI engine." |
| Offline | "You're offline — using on-device skills." |
| Rate limited | "Rate limit reached. Give it a moment and try again." |
| Tool timed out | "That took too long, so I stopped. Want to try again?" |
| Model looped | "I got stuck in a loop there. Could you narrow the request down?" |
| No match | "I didn't catch that." (treated as silence, not an error) |

Retryable vs non-retryable is tracked in `ModelResponse.Failure`; retryable
failures fall through to the offline backend instead of showing an error.

---

## 8. Extending Typhoon

### Add a tool

```kotlin
class MyTool @Inject constructor(private val context: Context) : TyphoonTool {
    override val name = "my_tool"
    override val description = "What it does, in one sentence the model can act on."
    override val parameters = Schemas.obj(
        required = listOf("input"),
        properties = mapOf("input" to Schemas.string("The thing")),
    )
    override suspend fun execute(args: Args): ToolOutcome {
        val input = args.requireString("input")
        return ToolOutcome(true, "Done with $input.", display = "✅ **$input**")
    }
}
```

Then add one line to `ToolModule`:

```kotlin
@Binds @IntoSet abstract fun myTool(tool: MyTool): TyphoonTool
```

That is the whole ceremony: schema, consent mapping (if needed), timeout,
isolation and model exposure are already handled.

### Add an AI backend

Implement `AiBackendClient` and bind it into the set in `AiModule`. The engine
picks a backend by settings + connectivity, so a local LLM (e.g. MediaPipe
LLM Inference) can be added without touching the UI.

### Add a local skill

Extend `SkillRouter.match()` with a matcher that returns a `MatchedSkill`, or add
a pattern to `VoiceCommandRouter`. Keep matchers conservative and add a negative
test to `SkillRouterTest`.

`SkillRouter` has **no** Android or persistence dependencies. Side effects go
through the small `SkillContext` interface (`saveNote`, `scheduleReminder`,
`runTool`), which `AppSkillContext` binds to the real repositories in
`AppModule.SkillsModule`. That is why the router can run in a plain JVM test:

```kotlin
val router = SkillRouter(SkillContext.NoOp)   // no Robolectric, no Hilt
assertEquals("Calculator", router.match("what is 2 + 2")?.skillName)
```

Two rules for new skills:

1. **Never invent a tool name.** `MatchedSkill.skillName` is a transcript label
   ("Timer", "Calculator"), not a registered tool. If the skill needs a real
   device action, call `context.runTool("device_status", "{}")`.
2. **Persist through the context, not directly.** A note skill that writes to
   the database itself cannot be tested without one — `context.saveNote(body)`
   can.

`SkillContext.NoOp` returns "not saved" style results, so a test can assert the
graceful-degradation path as easily as the happy one.
