# Security & privacy

Typhoon handles conversation history, personal memories, contact lookups, phone
calls and messages. That deserves a real threat model, not a privacy policy.

---

## 1. Threat model

### In scope

| Threat | Mitigation |
|---|---|
| **Stolen/lost device** | SQLCipher DB keyed by a passphrase held in the Android Keystore (hardware-backed where available). Without the Keystore entry the file is noise. Optional biometric/PIN app lock on top. |
| **Backup exfiltration** | `android:allowBackup="false"` + `data_extraction_rules.xml` excludes database, prefs, files and root from both cloud backup and device transfer. |
| **Malicious app reading our data** | Files are app-private; `FileProvider` grants are per-URI and read-only; no exported activities except the launcher/assist entry points. |
| **Prompt injection through tool output** | Tool results are data, not instructions. Consent checks live in `ToolManager`/repositories, not in the prompt, so injected text cannot grant itself permission. Side-effecting tools require `confirm=true`, which only the UI sets after a real confirmation. |
| **API key leakage** | Encrypted with Tink AES-256-GCM; the keyset is wrapped by an Android Keystore master key. Never logged, never in backups, never in source (CI uses `local.properties`, which is git-ignored). |
| **Notification content leakage** | Captured notifications live only in memory, capped at 120 entries, and are dropped when the process dies. Nothing is persisted. |
| **Audit log becoming a leak** | `AuditLogger.redact()` strips emails and digit runs ≥4 before writing; details are truncated to 200 chars. Message bodies are never logged. |
| **Network interception** | HTTPS only. The smart-home webhook is rejected unless it starts with `https://`. OkHttp's default TLS stack, no custom trust manager, no cleartext exceptions in the manifest. |
| **Over-broad permissions** | Personal-data permissions (`CALL_PHONE`, `SEND_SMS`, `READ_CONTACTS`, calendar) are declared but requested only in context, and each is mirrored by a consent toggle that can revoke it at runtime. |

### Explicitly out of scope

* Rooted or compromised devices with active malware.
* A malicious *system* keyboard reading the composer text.
* Side-channel attacks against the Keystore (hardware attacks).
* Physical coercion of the user — the app lock is a speed bump, not a vault.

### What Typhoon will never do

* Bypass Android permission or security models.
* Root, exploit or "adb-hack" the device.
* Read notifications without the user enabling Notification Access.
* Upload audio, images or documents without an explicit, visible action.
* Auto-install updates.
* Hide a capability behind an undisclosed permission.

---

## 2. Consent model

Two independent gates exist. **Both** must be open for a sensitive action.

```
OS permission (runtime grant)  ──┐
                                 ├──▶ action allowed
App consent (ConsentManager)   ──┘
```

| Capability key | UI title | Guards |
|---|---|---|
| `CLOUD_AI` | Cloud AI processing | Any Gemini call, including image/document text |
| `MEMORY` | Remember preferences | Any write to `memories`, any memory in a prompt |
| `PHONE_CALLS` | Place phone calls | `make_call` |
| `SMS` | Send SMS messages | `send_sms` |
| `CONTACTS` | Look up contacts | `find_contact` |
| `CALENDAR` | Read & write calendar | `manage_calendar` |
| `NOTIFICATION_READ` | Read notifications | `summarise_notifications` |
| `SMART_HOME` | Control smart home | `control_smart_home` |
| `ALWAYS_LISTEN` | Wake word in background | `WakeWordService` |

Consent is stored in DataStore as a string set, is revoked instantly, and every
grant/revoke is written to the audit log.

### A third gate: revocable OS special access

Some capability does not live in the Android runtime-permission model. Exact
alarms are the important one: on Android 12+ the user can revoke
`SCHEDULE_EXACT_ALARM` from system Settings at any time, including while Typhoon
is backgrounded.

| Special access | Checked by | Degradation |
|---|---|---|
| Exact alarms | `Permissions.canScheduleExactAlarms()` | `setAndAllowWhileIdle` — the reminder still fires, possibly a minute late |
| Notification listener | `Permissions.isNotificationAccessEnabled()` | `summarise_notifications` explains how to enable it |

Typhoon deliberately does **not** request `USE_EXACT_ALARM`: Play restricts it to
alarm-clock and calendar apps, and it cannot be revoked by the user. The Settings
screen re-reads these grants on resume (`LifecycleResumeEffect`) and shows an
actionable card when a reminder-related grant is missing, so the state on screen
never lags behind the state on the device.

### Confirmation, not just permission

`make_call` and `send_sms` require `confirm=true`. The tool returns
`requiresConfirmation` on the first call; the UI shows a sheet; only a user tap
re-invokes with `confirm=true`. **The model cannot set that flag itself** — even a
successful prompt injection hits this wall.

Additionally, both tools degrade gracefully:

* No `CALL_PHONE` → opens the dialer pre-filled (`ACTION_DIAL`) instead of dialling.
* No `SEND_SMS` → opens the messaging app with recipient and body (`ACTION_SENDTO`).

The user's own tap is always the final action in the degraded path.

---

## 3. Encryption at rest

```
User data ──AES-256-GCM (SQLCipher)──▶ typhoon.db
                    ▲
                    │ 32-byte random passphrase
             SecureKeyStore
                    ▲
                    │ encrypts
          Tink keyset (AES-256-GCM)
                    ▲
                    │ protects
        Android Keystore master key ("typhoon_master_key")
        [StrongBox / TEE where the device supports it]
```

* The passphrase is generated with `SecureRandom` on first launch.
* `SecureKeyStore` never writes plaintext to disk and never logs values.
* API keys follow the same path under distinct aliases.
* The app lock PIN is stored as `PBKDF2WithHmacSHA256(pin, salt, 20 000, 256-bit)`
  with a 16-byte random salt — never in plaintext, never recoverable.

---

## 4. Network surface

Typhoon talks to exactly six hosts, all HTTPS:

| Host | Purpose | Sends | Receives |
|---|---|---|---|
| `generativelanguage.googleapis.com` | Cloud model | system prompt + recent turns + tool schemas | text / tool calls |
| `api.open-meteo.com` | Weather | lat/lon | forecast JSON |
| `geocoding-api.open-meteo.com` | Place lookup | city name | coordinates |
| `feeds.bbci.co.uk` / `news.google.com` | Headlines | nothing or a topic | RSS |
| `html.duckduckgo.com` | Web search | the query | HTML (parsed locally) |
| your smart-home webhook | Device control | JSON command | status code |

Requests carry no user ID, no device ID, no advertising ID, and no cookies.
There is no telemetry, crash-reporting or analytics dependency in
`app/build.gradle.kts` — check for yourself.

---

## 5. Audit log

`audit_log` records *what happened*, never *what was said*:

```
call.placed            ‹number›
sms.sent               ‹number›
consent.granted        calendar
settings.api_key       updated
security.app_lock      enabled
privacy.erase_all      all local data
```

Visible in Settings → "Recent sensitive actions", capped at the newest 300 rows
(`AuditDao.trimTo`), and erased by "Erase conversations & history".

---

## 6. Hardening checklist (for contributors)

Before merging a change that touches data, permissions or network:

- [ ] Does it need a new permission? If yes, is there a matching consent toggle?
- [ ] Does it persist new data? If yes, is it in the encrypted DB and erasable?
- [ ] Does it use a new host? If yes, is it HTTPS, documented in this file, and
      key-free where possible?
- [ ] Does it log anything? If yes, does it go through `AuditLogger.redact()`?
- [ ] Does it call a side-effecting API? If yes, is there a confirmation gate?
- [ ] Does it handle `SecurityException` / missing permission without crashing?

---

## 7. Responsible disclosure

Found a vulnerability? Please open a private security advisory on GitHub rather
than a public issue, or email the maintainers listed in `SECURITY` metadata.
We aim to acknowledge within 72 hours.
