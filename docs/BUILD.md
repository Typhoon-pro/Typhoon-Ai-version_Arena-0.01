# Building Typhoon

## Toolchain

| Component | Version |
|---|---|
| JDK | 17 (Temurin or Android Studio's bundled JDK) |
| Gradle | 8.9 (via wrapper) |
| Android Gradle Plugin | 8.5.2 |
| Kotlin | 2.0.20 |
| compileSdk / targetSdk | 35 |
| minSdk | 26 |
| KSP | 2.0.20-1.0.25 |

## Bootstrap the Gradle wrapper

The `gradle/wrapper/gradle-wrapper.jar` binary is **not committed**. This keeps
the repository free of binary blobs and avoids the supply-chain habit of trusting
an opaque jar in review. `gradlew` and `gradlew.bat` are committed and will
generate/use the jar once it exists.

Pick one:

```bash
# A) If you have Gradle installed locally
gradle wrapper --gradle-version 8.9

# B) Android Studio
#    File → Open → select this folder → let the first Gradle sync run.
#    Studio creates the wrapper automatically.

# C) Verify what you got
./gradlew --version
```

After step A or B, `./gradlew` behaves exactly like a normal wrapper, including
in CI.

## Common commands

```bash
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:assembleRelease        # minified release APK (needs signing)
./gradlew :app:testDebugUnitTest      # JVM unit tests
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:lintDebug
./gradlew clean
```

Outputs land in `app/build/outputs/apk/<variant>/`.

## Release signing

Create `keystore.properties` in the repository root (already git-ignored):

```properties
storeFile=/absolute/path/to/typhoon-release.jks
storePassword=…
keyAlias=typhoon
keyPassword=…
```

Uncomment and adapt the `signingConfigs` block in `app/build.gradle.kts`. Never
commit the keystore or the properties file.

## Environment variables

| Property | Where | Purpose |
|---|---|---|
| `TYPHOON_GEMINI_API_KEY` | `gradle.properties` / `local.properties` | Dev-only default key baked into `BuildConfig`. **Leave empty for release.** |
| `TYPHOON_DEFAULT_BACKEND` | same | `gemini` (default) or `offline` |

`local.properties` takes precedence so per-machine keys never touch a shared file.

## Troubleshooting

**`AeadConfig` / Tink `NoSuchMethodError`** — Tink's registration API changed
between 1.9 and 1.13. This project targets 1.13; if you downgrade, change
`AeadConfig.register()` to `AeadConfig.register()` (still correct on 1.13) or use
`AndroidKeysetManager`'s implicit registration.

**ML Kit "model not downloaded"** — the app requests models on demand over the
network. First use of translation needs connectivity for a few MB.

**`SpeechRecognizer` unavailable** — some emulator images ship without a speech
service. The UI falls back to typing and says so.

**Exact alarms not firing** — Android 12+ requires `SCHEDULE_EXACT_ALARM`. Typhoon
detects this and uses inexact alarms (may be a minute late) rather than failing
silently.

**SQLCipher native library missing on x86 emulator** — use an arm64 emulator image
or the `google_apis` x86_64 system image with the bundled SQLCipher AAR.

## CI sketch

```yaml
- uses: actions/setup-java@v4
  with: { distribution: temurin, java-version: 17 }
- run: gradle wrapper --gradle-version 8.9
- run: ./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon
- uses: actions/upload-artifact@v4
  with: { name: typhoon-debug-apk, path: app/build/outputs/apk/debug/*.apk }
```
