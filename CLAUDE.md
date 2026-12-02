# Shoutbox (Android)

Location-based chat app. Users in the same geographic zone (an H3 "HexGroup") chat in that
zone's default channel or in user-created custom channels. Kotlin + Jetpack Compose,
single module `:app`, package `com.shoutboxapp.shoutbox`. Backend is a separate Go WebSocket server.

## Start of every session
1. Read `docs/ROADMAP.md` (what we're building, what's ticked off).
2. Read the newest entry in `docs/PROGRESS.md` (where we left off).
3. Backend contract: `docs/api/backend-spec.md`; unresolved gaps: `docs/api/open-questions.md`.

## End of every session
- Tick finished items in `docs/ROADMAP.md` and update milestone status.
- Add a new entry at the top of `docs/PROGRESS.md`: Done / Next / Notes.
- Record answered questions in `docs/api/open-questions.md` as **DECIDED**.

## Working with the owner
The owner isn't fluent in Kotlin/Compose. Explain Android decisions briefly in plain terms.
Prefer conventional, well-documented patterns. Keep changes small and reviewable: one roadmap item per branch/PR.

## Build & run
- Debug build: `./gradlew assembleDebug` (release builds need the signing keys in `local.properties`, see `shoutbox.keystore.*`)
- Unit tests: `./gradlew test`
- Instrumented tests (needs emulator/device): `./gradlew connectedAndroidTest`
- Emulator reaches the host machine's backend at `10.0.2.2:8080`.
- Mock backend (no Go server needed): `tools/mock-server/` (Python). Setup and run steps in its README.
  Self-check: `cd tools/mock-server && .venv/bin/python smoke_test.py`.

## Current architecture (after M1)
- `ShoutboxApp` (`@HiltAndroidApp`) → Hilt DI. `di/DatabaseModule` provides `AppDatabase` + DAOs;
  everything else uses `@Inject constructor`.
- `MainActivity` (`@AndroidEntryPoint`) gets activity-scoped `ShoutsViewModel` / `NameViewModel` via
  `by viewModels()`. It asks for location permission once, forwards the FCM token, network-available and
  onResume events to `ShoutsViewModel`, and hosts the NavHost: `launch` → `name` → `chat` (`Routes`).
- Data layer (`data/`):
  - `remote/ShoutboxSocket`: Java-WebSocket client, `BuildConfig.WS_URL`, exponential backoff, exposes
    `isConnected` / `incoming`.
  - `remote/Protocol`: kotlinx.serialization types for the **v1** protocol (`type: token|chat`,
    responses keyed by `typeofresponse`). M2 replaces this.
  - `ShoutRepository`: registers on every (re)connect once FCM token + location are known, parses
    incoming messages, writes them to Room. `messages` Flow reads Room (single source of truth).
  - `NameRepository`: saved display name; runs `LegacyDataImporter` before first read.
  - `local/AppDatabase`: one Room DB, file `notification_database`, v3 (`notification_table`, `name_table`).
- `location/LocationProvider`: reads location (never requests permission).
- `PushNotificationService` (`@AndroidEntryPoint`): FCM data → Room; notification payload → system notification.
- `NetworkMonitor`: LiveData of connectivity, observed by MainActivity.
- Tests: `app/src/test/.../data/remote/ProtocolTest.kt` (JVM). `AppMainUiTest` (instrumented) is old and needs a backend.

Toolchain is old (AGP 8.1.2, Kotlin 1.8.10, Gradle 8.0, Compose compiler 1.4.3). Build with Android Studio's
JBR: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` (system JDK 21 is too new for Gradle 8.0).
Update this section whenever the architecture changes.

## Conventions
- JSON via kotlinx.serialization data classes, never string templates.
- Dependencies via Hilt; ViewModels are `@HiltViewModel`, currently activity-scoped via `by viewModels()` in MainActivity.
- UI state exposed as `StateFlow` from ViewModels; screens collect with `collectAsStateWithLifecycle()`.
- **Mock server stays in sync with the app's protocol.** Any change to what the app sends or expects
  over the socket (`data/remote/Protocol.kt`, and the v2 types from M2 on) must update
  `tools/mock-server/mock_server.py` and `smoke_test.py` in the same PR, and the smoke test must pass.
  Use the mock to test such changes on the emulator before testing against the real backend.
- No secrets in tracked files; signing config and server URLs come from `local.properties` / `BuildConfig`.
