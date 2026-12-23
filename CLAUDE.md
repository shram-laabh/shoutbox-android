# Shoutbox (Android)

Location-based chat app. Users in the same geographic zone (an H3 "HexGroup") chat in that
zone's default channel or in user-created custom channels. Kotlin + Jetpack Compose,
single module `:app`, package `com.shoutboxapp.shoutbox`. Backend is a separate Go WebSocket server.

## Start of every session
1. Read `docs/ROADMAP.md` (what we're building, what's ticked off).
2. Read the newest entry in `docs/PROGRESS.md` (where we left off).
3. Backend contract: `docs/api/backend-spec.md`; exact JSON messages: `docs/api/wire-format.md`; unresolved gaps: `docs/api/open-questions.md`;
   backend bugs found from the app side: `docs/api/backend-bugs.md` (add new ones there, not in app docs).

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

## Current architecture (after M3b)
- `ShoutboxApp` (`@HiltAndroidApp`) → Hilt DI. `di/DatabaseModule` provides `AppDatabase` + DAOs;
  `di/SocketModule` provides the v1 `ShoutboxSocket`, the v2 one (qualifier `@V2Socket`) and `V2Client`;
  everything else uses `@Inject constructor`.
- `MainActivity` (`@AndroidEntryPoint`) gets activity-scoped `SessionViewModel` / `ShoutsViewModel` via
  `by viewModels()`. It asks for location permission once, forwards network-available and onResume events
  to both, and hosts the NavHost (`Routes`: `launch`, `login`, `username`, `chat`). `FollowSession` navigates whenever
  the session state changes (signed out → login, no username → username, else chat) and clears the back stack.
  Login and username screens get their own ViewModels with `hiltViewModel()` (`LoginViewModel`, `UsernameViewModel`).
- Data layer (`data/`):
  - `remote/ShoutboxSocket` (implements `remote/FrameTransport`): Java-WebSocket client for one URL, exponential
    backoff, exposes `isConnected` / `incoming`. v1 uses `BuildConfig.WS_URL`, v2 `BuildConfig.WS_V2_URL`.
  - `remote/Protocol`: kotlinx.serialization types for the **v1** protocol (`type: token|chat`,
    responses keyed by `typeofresponse`). Still what the app runs on; M3 moves the app to v2 and removes it.
  - `remote/v2/` (**protocol v2**, `docs/api/wire-format.md`; built in M2, not used by the app until M3):
    `V2Messages` (payload classes, `Operations` = request type + reply type, `ErrorCode`, `V2Error`, `V2Result`),
    `V2Wire` (envelope JSON), `V2Client` (`call(op, request)` sends with a fresh `requestId` and returns the
    matching reply, or Timeout / ConnectionLost / NotConnected / Server error; `pushes` Flow for `message`),
    `V2ErrorMessages` (error → string resource, `isRetryable`).
  - `FcmTokenRepository`: the FCM token (`ensure()` retries with backoff and a per-attempt timeout via
    `data/Retry.kt`; `onNewToken` from `PushNotificationService`). `location/LocationRepository`: last known location.
    Both shared by v1 and v2.
  - `auth/` (**v2 login**, M3a/M3b): `PhoneAuth` / `FirebasePhoneAuth` (SMS code via Firebase, as a Flow of
    events), `InputRules` (+91 number, username rules), `SessionManager` (connects only while started + signed in;
    `tokenAuth` on every connection, `TOKEN_INVALID` → Firebase ID token → `userAuth`, else signed out; retries;
    `completeSignIn`, `setUsername`, `logout`, `updateFcmToken`; `state` + `isReady`), `SessionStore` /
    `DataStoreSessionStore` (token encrypted with an Android Keystore key, excluded from backups),
    `FirebaseIdTokens`. Provided by `di/AuthModule`.
  - `ShoutRepository` (v1): registers on every (re)connect
    once FCM token + location are known, refuses to send shouts before that (`SendResult.NOT_REGISTERED`), parses
    incoming messages, writes them to Room. `messages` Flow reads Room (single source of truth).
  - `NameRepository` + `LegacyDataImporter`: old display name, **unused since M3b** (removed in M3c).
  - `local/AppDatabase`: one Room DB, file `notification_database`, v3 (`notification_table`, `name_table`).
- `location/LocationProvider`: reads location (never requests permission).
- `PushNotificationService` (`@AndroidEntryPoint`): FCM data → Room; notification payload → system notification.
- `NetworkMonitor`: LiveData of connectivity, observed by MainActivity.
- Tests (JVM): `data/remote/ProtocolTest.kt`, `data/RetryTest.kt` (uses kotlinx-coroutines-test virtual time),
  `data/remote/v2/` (`V2WireTest`: every example in wire-format.md; `V2ClientTest`: fake transport;
  `V2ErrorMessagesTest`), `data/auth/SessionManagerTest` (fake transport, store and Firebase; shared
  `data/remote/FakeTransport`), `data/auth/InputRulesTest`. `AppMainUiTest` (instrumented) is old and needs a backend.

Toolchain (M1.5, 2026-12-22): AGP 9.5.3, Gradle 9.9.4, Kotlin 2.4.21 with the Compose compiler plugin, KSP 2.3.16 for
Room and Hilt (no kapt). AGP 9 compiles Kotlin itself ("built-in Kotlin"): the app module does not apply
`org.jetbrains.kotlin.android`; the root `build.gradle.kts` only pins its version. Kotlin stays on 2.4.x until Hilt
supports 2.5 metadata. Needs JDK 17+ (Android Studio's JBR works:
`JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`) and a current Android Studio to sync.
Update this section whenever the architecture changes.

## Conventions
- JSON via kotlinx.serialization data classes, never string templates.
- Dependencies via Hilt; ViewModels are `@HiltViewModel`, currently activity-scoped via `by viewModels()` in MainActivity.
- UI state exposed as `StateFlow` from ViewModels; screens collect with `collectAsStateWithLifecycle()`.
- No secrets in tracked files; signing config and server URLs come from `local.properties` / `BuildConfig`.
