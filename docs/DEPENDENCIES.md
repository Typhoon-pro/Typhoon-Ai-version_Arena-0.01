# Dependencies

Typhoon deliberately keeps its dependency surface small and every entry is
justified. Versions are centralised in `gradle/libs.versions.toml`.

## Runtime

| Library | Version | Why it is here | License |
|---|---|---|---|
| `androidx.core:core-ktx` | 1.13.1 | Kotlin extensions used throughout | Apache-2.0 |
| `androidx.activity:activity-compose` | 1.9.2 | `setContent`, result contracts | Apache-2.0 |
| `androidx.lifecycle:*` | 2.8.5 | ViewModel + `collectAsStateWithLifecycle` | Apache-2.0 |
| `androidx.compose:compose-bom` | 2024.09.02 | Consistent Compose versions | Apache-2.0 |
| `androidx.compose.material3` | via BOM | Material Design 3 components | Apache-2.0 |
| `androidx.compose.material:material-icons-extended` | via BOM | The icon set used in nav and settings | Apache-2.0 |
| `androidx.navigation:navigation-compose` | 2.8.1 | Type-safe-ish route graph | Apache-2.0 |
| `androidx.core:core-splashscreen` | 1.0.1 | Backwards-compatible splash API | Apache-2.0 |
| `com.google.dagger:hilt-*` | 2.52 | DI; keeps constructors honest | Apache-2.0 |
| `androidx.hilt:hilt-navigation-compose` | 1.2.0 | `hiltViewModel()` | Apache-2.0 |
| `androidx.hilt:hilt-work` | 1.2.0 | Worker injection | Apache-2.0 |
| `androidx.work:work-runtime-ktx` | 2.9.1 | Weekly update check | Apache-2.0 |
| `androidx.room:*` | 2.6.1 | Typed SQL with Flow | Apache-2.0 |
| `net.zetetic:android-database-sqlcipher` | 4.5.4 | Encryption at rest (AES-256) | BSD-style / Zetetic |
| `androidx.datastore:datastore-preferences` | 1.1.1 | Settings + consent grants | Apache-2.0 |
| `androidx.security:security-crypto` | 1.1.0-alpha06 | Encrypted prefs available as a fallback path | Apache-2.0 |
| `androidx.biometric` | 1.2.0-alpha05 | App lock | Apache-2.0 |
| `com.google.crypto.tink:tink-android` | 1.13.0 | Apple-grade AEAD for API keys | Apache-2.0 |
| `com.squareup.okhttp3:okhttp` | 4.12.0 | HTTP for Gemini, weather, news, search, webhooks | Apache-2.0 |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.7.2 | JSON without reflection | Apache-2.0 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 | Async everywhere | Apache-2.0 |
| `com.google.mlkit:text-recognition` | 16.0.1 | On-device OCR | ML Kit terms |
| `com.google.mlkit:barcode-scanning` | 17.3.0 | QR + 1D barcodes | ML Kit terms |
| `com.google.mlkit:language-id` | 17.0.2 | Source-language detection | ML Kit terms |
| `com.google.mlkit:translate` | 17.0.2 | On-device translation | ML Kit terms |
| `com.tom-roush:pdfbox-android` | 2.0.31 | PDF text extraction | Apache-2.0 |

### Notes on the heavier choices

* **ML Kit** models are downloaded on demand and executed on-device. No image or
  text is sent to Google by these APIs. If that changes in a future ML Kit
  release, the tool must be re-reviewed against `SECURITY.md`.
* **Tink** rather than raw `KeyGenerator` because keyset rotation and versioning
  matter for long-lived encrypted secrets.
* **SQLCipher** rather than field-level encryption because it protects *all*
  columns, including indices, with one audit point.
* **OkHttp** rather than a full HTTP client SDK to keep the network surface
  visible in five small files.

## Build-time only

| Plugin | Version |
|---|---|
| Android Gradle Plugin | 8.5.2 |
| Kotlin + Compose compiler plugin | 2.0.20 |
| KSP | 2.0.20-1.0.25 |
| Hilt Gradle plugin | 2.52 |

## Test-only

| Library | Version |
|---|---|
| JUnit 4 | 4.13.2 |
| MockK | 1.13.12 |
| kotlinx-coroutines-test | 1.9.0 |
| androidx.test.ext:junit | 1.2.1 |
| Espresso | 3.6.1 |
| Compose UI test | via BOM |

## What is intentionally absent

| Not included | Why |
|---|---|
| Firebase / Crashlytics / Analytics | No telemetry. See `SECURITY.md` §4. |
| Facebook / ad SDKs | No advertising, ever. |
| Retrofit / Moshi / Gson | OkHttp + kotlinx.serialization is enough and smaller. |
| A bundled LLM runtime | Would add 300 MB+; the offline layer is deterministic instead. See `ROADMAP.md`. |
| Coil / Glide | Images are decoded once for OCR and never rendered in a list, so an image loader earns no keep. |
| `QUERY_ALL_PACKAGES` | Replaced by `<queries>` for launcher discovery. |
