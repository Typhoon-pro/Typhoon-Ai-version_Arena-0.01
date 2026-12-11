# Typhoon

**A calm, capable Android AI assistant that runs on your phone — and answers to you.**

Typhoon listens, speaks, remembers what you allow it to remember, sees through the
camera, and operates real Android features (alarms, reminders, notes, calendar,
calls, messages, apps, media, maps, battery) through official APIs only. It works
**fully offline** for its core skills, and reaches a cloud model only when *you*
switch that on.

<p align="center">
  <img src="docs/preview.jpg" alt="Typhoon UI preview" width="760" />
</p>

> The render above is a design target for the **Voice** screen: the orb, the
> listening waveform, the glass dock. The shipping UI is Jetpack Compose in
> `app/src/main/java/ai/typhoon/app/ui`, and the live, interactive version of it
> is [`preview/index.html`](preview/index.html) — open it in any browser, no build
> tools needed. See [`docs/PREVIEW.md`](docs/PREVIEW.md).

---

## Why this exists

Voice assistants on Android tend to be either cloud-only black boxes or thin
wrappers around `Intent`s. Typhoon is an attempt at the middle: a single app that

* **acts locally first** — timers, reminders, notes, maths, conversions, device
  status and app launching never need a network,
* **asks before it acts** — calls, messages, calendar writes and settings changes
  are gated behind explicit consent and a confirmation,
* **is auditable** — every saved memory and sensitive action is visible and
  deletable inside the app,
* **degrades honestly** — when it cannot do something, it says so and explains why.

---

## Feature map

| Area | What works | Where |
|---|---|---|
| **Conversation** | Chat with context window, auto-titling, tool-call loop, minimum 4-turn memory | `features/chat`, `ai/AiEngine.kt` |
| **Voice** | Speech-to-text (platform recogniser), TTS with audio focus + ducking, hands-free loop | `voice/` |
| **Wake word** | Opt-in background `"Hey Typhoon"` listener (foreground service, persistent notification) | `voice/wake/` |
| **Offline skills** | Timer, alarm, reminder, note, calculator, unit conversion, time, device status | `ai/skills/` |
| **Memory** | Consent-gated facts, keyword retrieval, per-fact forget | `data/MemoryRepository.kt` |
| **Vision** | QR/barcode scanning, OCR, PDF + text extraction — all on-device | `vision/` |
| **Android actions** | Call, SMS, calendar, apps, links, maps, media, volume, notifications, file share | `tools/` |
| **Web** | Search (DuckDuckGo HTML), weather (Open-Meteo), news (RSS) — no API keys required | `tools/WebTool.kt`, `WeatherTool.kt`, `NewsTool.kt` |
| **Translate** | ML Kit on-device translation, 30+ languages | `tools/TranslateTool.kt` |
| **Smart home** | Provider-neutral HTTPS webhook (Home Assistant, Homey, IFTTT, Node-RED) | `tools/SmartHomeTool.kt` |
| **Security** | SQLCipher DB, Tink-encrypted API keys, biometric/PIN app lock, audit log | `security/`, `data/db/` |
| **Updates** | Weekly GitHub Release check with in-app notification (never auto-installs) | `work/UpdateCheckWorker.kt` |

---

## Quick start

### Requirements

* Android Studio **Ladybug** (or newer) / AGP 8.5+
* JDK **17**
* Android SDK **35**, `minSdk 26` (Android 8.0)
* A device or emulator with Google Play services (for ML Kit's on-demand models)

### Build

```bash
git clone https://github.com/Typhoon-pro/Typhoon-Ai-version_Arena-0.01.git
cd Typhoon-Ai-version_Arena-0.01

# One-time: generate the Gradle wrapper jar (not committed — see docs/BUILD.md)
gradle wrapper --gradle-version 8.9

./gradlew :app:assembleDebug
# APK → app/build/outputs/apk/debug/app-debug.apk
```

Open the folder in Android Studio instead and the wrapper is generated
automatically during the first sync.

### Enable the cloud model (optional)

1. Create a Gemini API key at <https://aistudio.google.com/apikey>.
2. Launch Typhoon → **Settings → AI engine → API key** and paste it.
3. The key is encrypted with a hardware-backed Android Keystore key and never
   leaves the device except in the request to Google.

> For CI/debug builds you can instead set `TYPHOON_GEMINI_API_KEY` in
> `gradle.properties` or `local.properties`. Never commit a real key, and never
> set it for release builds.

### Grant permissions

Everything is optional and requested in context:

| Permission | Needed for | Requested when |
|---|---|---|
| `RECORD_AUDIO` | Voice input, wake word | First tap on the mic |
| `CAMERA` | QR / OCR scanning | First scan |
| `POST_NOTIFICATIONS` | Reminders, wake-word notice | First launch of voice |
| `CALL_PHONE` | Direct dialling (falls back to the dialer) | First confirmed call |
| `SEND_SMS` | Sending (falls back to a drafted message) | First confirmed message |
| `READ_CONTACTS` | "Call Mum" resolution | First contact lookup |
| `READ/WRITE_CALENDAR` | Reading/creating events | First calendar action |
| Notification access | "What did I miss?" | Toggled in Settings |

---

## Architecture

```
┌──────────────────────────── Compose UI (MVVM) ────────────────────────────┐
│  ChatScreen · VoiceScreen · VisionScreen · MemoryScreen · SettingsScreen   │
│  TyphoonOrb · VoiceWaveform · GlassCard           (design system)          │
└───────────────▲──────────────────────────────────────────▲────────────────┘
                │ StateFlow<UiState>                        │
┌───────────────┴──────────────┐            ┌──────────────┴────────────────┐
│  ViewModels (Hilt)           │            │  Voice: STT ⇄ TTS ⇄ WakeWord  │
└───────────────▲──────────────┘            └───────────────────────────────┘
                │
┌───────────────┴─────────────────── AiEngine ──────────────────────────────┐
│  1. SkillRouter (deterministic, offline)                                  │
│  2. Tool loop with model tool-calls (max 5 hops)                          │
│  3. OfflineBackend fallback                                               │
└───────┬──────────────────┬──────────────────────────────┬─────────────────┘
        │                  │                              │
┌───────▼───────┐  ┌───────▼────────┐            ┌────────▼────────────────┐
│  PromptBuilder│  │ ToolManager    │            │ MemoryRepository        │
│  (personality)│  │ 25 TyphoonTool │            │ consent-gated retrieval │
└───────────────┘  └───────┬────────┘            └────────┬────────────────┘
                           │                              │
        ┌──────────────────┼──────────────┬───────────────┴────────┐
        ▼                  ▼              ▼                        ▼
   Android APIs       Network         ML Kit                Room (SQLCipher)
   (AlarmManager,   (OkHttp:        (barcode, OCR,         conversations,
    Telephony,       Gemini,          translation)          memories, notes,
    Calendar,        weather,                               reminders, audit
    MediaSession)    news, search)
```

**Design rules the code follows**

1. *Offline first.* Anything deterministic runs in `SkillRouter` before a model
   is consulted. A timer never needs a network.
2. *One tool, one file.* Each capability implements `TyphoonTool` and is
   registered once in `ToolModule`. Adding a capability never edits the engine.
3. *Consent is code, not copy.* `ConsentManager` grants are checked inside
   `ToolManager` and the repositories, so a prompt injection cannot bypass them.
4. *No hidden state.* Every store has a visible, erasable surface in Memory or
   Settings.

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for module-by-module detail.

---

## Privacy posture (short version)

| Data | Where it lives | Leaves the device? |
|---|---|---|
| Conversations | SQLCipher DB | Only the context window, only when cloud AI is on |
| Memories | SQLCipher DB | Only as prompt context, only when cloud AI is on |
| Notes / reminders | SQLCipher DB | No |
| API keys | Keystore-backed encrypted store | Only as the auth header to the provider |
| Camera images | Processed in memory / short-lived cache | No |
| Documents | Parsed locally; extracted **text** may be summarised | Only if you ask a cloud question about it |
| Notifications | In-memory ring buffer (≤120) | No; cleared when the process dies |
| Audit log | SQLCipher DB, redacted | No |

No analytics SDK, no crash reporter, no ad ID, no telemetry endpoint.
Cloud backups are disabled in the manifest and extraction rules.

Full detail, including the threat model, is in [`docs/SECURITY.md`](docs/SECURITY.md).

---

## Repository layout

```
app/
  src/main/java/ai/typhoon/app/
    ai/            AiEngine, backends, PromptBuilder, skills (router, math, units)
    data/          repositories, Room DB + DAOs, SettingsStore (DataStore)
    di/            Hilt modules
    features/      chat, voice, vision, memory, settings, reminders
    plugin/        TyphoonTool contract, ToolManager, JSON-schema DSL
    security/      SecureKeyStore, AppLock, ConsentManager, AuditLogger
    tools/         the 25 built-in tools + Android services
    ui/            theme + design system (orb, waveform, glass, nav)
    vision/        VisionEngine, DocumentReader, DocumentInsights
    voice/         SpeechRecognizerManager, SpeechOutput, wake word
    work/          UpdateCheckWorker
  src/test/        unit tests (math, time, units, routing, wake word, versions)
  src/androidTest/ Compose smoke test
docs/              architecture, security, tools, build, roadmap, design
preview/           standalone interactive HTML preview of the UI
```

---

## The 25 built-in tools

`calculate` · `convert_units` · `get_current_time` · `set_timer` · `set_alarm`
· `create_reminder` · `manage_notes` · `remember_fact` · `device_status`
· `open_app_or_link` · `web_search` · `get_weather` · `get_news` · `open_maps`
· `control_media` · `share_file` · `find_contact` · `make_call` · `send_sms`
· `manage_calendar` · `summarise_notifications` · `control_smart_home`
· `summarise_text` · `translate` · `read_document`

Each is documented in [`docs/TOOLS.md`](docs/TOOLS.md), including which are
side-effecting and which require consent.

---

## Testing

```bash
./gradlew :app:testDebugUnitTest          # ~40 JVM unit tests, no device needed
./gradlew :app:connectedDebugAndroidTest  # Compose smoke test (device/emulator)
./gradlew :app:lintDebug
```

The unit tests target the parts where a bug is a real-world failure: the maths
parser, time parsing, unit conversion, the skill router's false-positive rate,
and wake-word fuzz matching.

---

## Contributing

* Keep new capabilities as `TyphoonTool` implementations.
* Never widen a tool's surface without updating `docs/TOOLS.md` and the consent
  table in `docs/SECURITY.md`.
* No new permissions without a matching consent toggle.
* Run `./gradlew :app:testDebugUnitTest` before opening a PR.

---

## License

Released under the **Apache License 2.0** — see [`LICENSE`](LICENSE).
Third-party components and their licenses are listed in
[`docs/DEPENDENCIES.md`](docs/DEPENDENCIES.md).

---

*Typhoon is named for the calm eye at the centre of the storm: fast, precise and
quiet where it matters. It will never pretend to be more certain than it is.*
