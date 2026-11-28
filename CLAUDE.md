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
- Debug build: `./gradlew assembleDebug`
- Unit tests: `./gradlew test`
- Instrumented tests (needs emulator/device): `./gradlew connectedAndroidTest`
- Emulator reaches the host machine's backend at `10.0.2.2:8080`.

## Current architecture (pre-M1, legacy)
- `MainActivity` builds `NameViewModel` and `ShoutsViewModel` by hand (no DI) and hosts a Compose `NavHost`:
  `launch` → `name` → `chat/{dataKey}`.
- `viewmodels/ShoutsViewModel.kt` holds nearly all logic: the Java-WebSocket client, hand-built JSON
  (`type: token | chat`), location sending, the Room writes, and the chat state.
- Room: `notification/` package. Three databases exist by accident
  (`app_database`, `notification_database`, `name_database`); M1 merges them.
- FCM: `PushNotificationService` saves data payloads to Room and shows notifications.
- Location: `PermissionManagerSingleton` → `PermissionManager` → FusedLocationProvider.
- `NetworkMonitor` triggers WebSocket reconnects.
- Dead code slated for removal in M1: `ChatViewModel`, `ChatServerRepository`, `ChatScreen`, `ExperimentScreen`,
  `NotificationForegroundService`, `SaveNotificationJobService`, `SaveNotificationWorker`,
  `notificationworker/`, `SharedPreferenceStore`, `AppNavigation.kt`, `repositories/Websocket.kt`.

Update this section as M1 lands; it should always describe the code as it is.

## Conventions (target, applied from M1 on)
- JSON via kotlinx.serialization data classes, never string templates.
- Dependencies via Hilt; ViewModels obtained with `hiltViewModel()`.
- UI state exposed as `StateFlow` from ViewModels; screens collect with `collectAsStateWithLifecycle()`.
- No secrets in tracked files; signing config and server URLs come from `local.properties` / `BuildConfig`.
