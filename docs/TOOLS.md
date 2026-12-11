# Tool reference

Every capability the model (or the local router) can invoke. Each tool is one
class in `app/src/main/java/ai/typhoon/app/tools/`, registered in `ToolModule`.

**Legend**
· 🟢 works offline · 🔵 needs network · ⚠️ side-effecting (confirmation/consent) ·
🔐 requires a consent capability

---

## Time & productivity

### `set_timer` 🟢
Start an in-process countdown. Observable via `Timers.active`; fires a
`Timers.finished` event the UI reacts to.
| Arg | Type | Notes |
|---|---|---|
| `duration_seconds` | int | or… |
| `duration` | string | "2 hours 15 minutes" |
| `label` | string | optional |

Max 24 h (longer → use an alarm).

### `set_alarm` 🟢 ⚠️
Hands the alarm to the system Clock app via `AlarmClock.ACTION_SET_ALARM`.
No privileged permissions; the user owns the alarm afterwards.
| Arg | Type |
|---|---|
| `time` | "HH:mm" |
| `natural_time` | "tomorrow at 7:30 am" |
| `label` | string |

### `create_reminder` 🟢 ⚠️
Persists to Room and schedules `AlarmManager.setExactAndAllowWhileIdle`, degrading
to `setAndAllowWhileIdle` when exact alarms are not permitted. Repeat rules:
`NONE | DAILY | WEEKLY | WEEKDAYS`.
| Arg | Type |
|---|---|---|
| `title` | string (required) |
| `trigger_iso` | ISO local datetime |
| `natural_time` | phrase |
| `repeat` | enum |
| `notes` | string |

### `manage_notes` 🟢
`action: create | append | search | list`. Appending targets the most recent note.

### `remember_fact` 🟢 🔐(`MEMORY`) ⚠️
Writes a user-approved fact. Refuses when consent is off. Explicitly told not to
store secrets, financial data or health records.

### `get_current_time` 🟢
Local time, date, timezone, ISO instant.

### `calculate` 🟢
Safe recursive-descent arithmetic: `+ - * / % ^`, parentheses, `sqrt sin cos tan
ln log abs`, `pi`, `e`. No script engine, so no code execution path exists.

### `convert_units` 🟢
Length, mass, volume, time, data size, temperature and speed.

---

## Device & Android

### `device_status` 🟢
Battery %, charging state, free/total storage, connection type and SSID,
manufacturer/model/Android version. Read-only.

### `open_app_or_link` 🟢
Opens a launcher-visible app (matched by spoken name) or a URL. Uses `<queries>`
in the manifest instead of `QUERY_ALL_PACKAGES`.

### `control_media` 🟢
`toggle play pause next previous stop`, plus `volume_up/down/mute/unmute/set_volume`
with a `stream` selector (media/alarm/ring).

### `open_maps` 🟢
`geo:` map or `google.navigation:` turn-by-turn, with a browser fallback.

### `share_file` 🟢 ⚠️
Writes text to a private cache file and shares it through `FileProvider` with a
time-limited read grant.

### `find_contact` 🟢 🔐(`CONTACTS`)
Name → number lookup over `ContactsContract`, exact-match preferred.

### `make_call` 🟢 🔐(`PHONE_CALLS`) ⚠️
Requires `confirm=true`. Without `CALL_PHONE` it opens the dialer pre-filled.
Logged as `call.placed` with the number redacted.

### `send_sms` 🟢 🔐(`SMS`) ⚠️
Requires `confirm=true`. Without `SEND_SMS` it drafts in the messaging app.

### `manage_calendar` 🟢 🔐(`CALENDAR`) ⚠️
`list` (next N days from `Instances`) or `create`. Creation prefers the calendar
app's own confirmation UI unless `WRITE_CALENDAR` is granted.

### `summarise_notifications` 🟢 🔐(`NOTIFICATION_READ`)
Groups recent captured notifications by app. Reads the in-memory buffer only.

---

## Web & content

### `get_weather` 🔵
Open-Meteo current conditions + 1–3 day forecast, with geocoding by city name.
No API key.

### `get_news` 🔵
Top world headlines (BBC RSS) or a topic (Google News RSS), parsed locally into
title + link + snippet.

### `web_search` 🔵
DuckDuckGo HTML endpoint, results parsed and extractively summarised, with links.
Falls back to opening the search in the browser if the markup changes.

### `translate` 🟢
ML Kit on-device translation. Accepts ISO codes or spoken names ("Swahili",
"French"). Models download on first use and stay local.

### `summarise_text` 🟢
Extractive summariser — sentence scoring by term frequency with positional
weighting. Works with zero network.

### `read_document` 🟢
Operates on text already extracted by `DocumentReader`: `summary`, `key_points`,
or `answer` for a question (passage retrieval).

### `control_smart_home` 🔵 🔐(`SMART_HOME`) ⚠️
POSTs `{"device","action","value","source"}` to a user-configured HTTPS webhook.
Provider-neutral: works with Home Assistant, Homey, IFTTT, Node-RED. The URL is
stored encrypted and rejected unless it starts with `https://`.

---

## Adding a tool

1. Create `MyTool.kt` implementing `TyphoonTool`.
2. Declare `capabilities` if it touches sensitive data.
3. Bind it in `ToolModule` with `@Binds @IntoSet`.
4. Document it here and in the consent table in `SECURITY.md`.
5. Add it to `SkillRouterTest` if it should also be reachable offline.

The model sees the tool automatically on the next request — no other wiring.
