# Shoutbox (Android)

Location-based chat app. Users in the same geographic zone (an H3 "HexGroup") chat in that
zone's default channel or in user-created custom channels. Kotlin + Jetpack Compose,
single module `:app`, package `com.shoutboxapp.shoutbox`. Backend is a separate Go WebSocket server.

## Start of every session
1. Read `docs/ROADMAP.md` (what we're building, what's ticked off).
2. Read the newest entry in `docs/PROGRESS.md` (where we left off).
3. Backend contract: `docs/api/backend-spec.md`; exact JSON messages: `docs/api/wire-format.md`; unresolved gaps: `docs/api/open-questions.md`;
   backend bugs found from the app side: `docs/api/backend-bugs.md` (add new ones there, not in app docs).
   Scaling ideas for later (not planned): `docs/SCALING.md`.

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

## Current architecture (after M5, 2026-12-24: protocol v2 with zones, channels, moderation, history and replies)
- `ShoutboxApp` (`@HiltAndroidApp`) → Hilt DI; injects `ChatRepository` so it saves incoming messages from app start;
  creates the "Messages" notification channel (`notifications/MessageNotifications`); starts/stops `SessionManager`
  with `ProcessLifecycleOwner`, so the connection is open only while the app is on screen (in the background the
  server sends FCM pushes instead).
  Also injects `ChannelRepository` and `BlockRepository`, for the same reason.
  `di/DatabaseModule` provides `AppDatabase`, `MessageDao`, `ChannelDao` and `BlockedUserDao`; `di/SocketModule` provides the one
  `ShoutboxSocket` (`BuildConfig.WS_V2_URL`), `V2Client`, `ChatRepository`, `ChannelRepository` and `BlockRepository`; `di/AuthModule` provides `SessionManager` and binds the
  auth interfaces; everything else uses `@Inject constructor`.
- `MainActivity` (`@AndroidEntryPoint`) gets the activity-scoped `SessionViewModel` via `by viewModels()` (session
  state, network/resume, location refresh, logout). It asks for location permission once and hosts the NavHost
  (`Routes`: `launch`, `login`, `username`, `channels`, `channel/{channelId}?channelName=…`, `blocked`). `FollowSession` navigates whenever the
  session state changes (signed out → login, no username → username, else channels) and clears the back stack; an
  open channel counts as part of `channels`. A tapped notification starts (or, `singleTop`, re-enters) MainActivity
  with `channelId`/`channelName` extras → `SessionViewModel.openChannel` → `FollowNotificationTaps` opens that channel
  over the list once signed in; the name in the route is the title until the channel is stored. Test tags are exposed
  as resource ids (`testTagsAsResourceId`) for UI Automator. Each screen gets its own ViewModel with `hiltViewModel()`
  (`LoginViewModel`, `UsernameViewModel`, `ChannelListViewModel`, `ChatViewModel`, which reads `channelId` from the
  route via `SavedStateHandle`). Screens: `ChannelListScreen` (current zone + "Previous areas"; "+" → create dialog; ⋮ → Blocked users, Privacy policy, Terms of use, Log out, Delete account),
  `BlockedUsersScreen` (`BlockedUsersViewModel`; unblock),
  `ChatAppScreen` (one channel; long-press → Reply (strip above the input, quote above each reply); Join button, ⋮ menu: members (a ⋮ per member: Mute/Unmute and Remove for the
  creator, Block/Unblock), notifications, leave, delete; long-press someone's message → Report, Block, Vote to mute (default
  channel) or Mute (creator); moderation lines in the chat; "muted until …" in place of the input while muted;
  read-only notice from `data/ChannelAccess` when sending isn't possible).
- Data layer (`data/`):
  - `remote/ShoutboxSocket` (implements `remote/FrameTransport`): Java-WebSocket client for one URL, exponential
    backoff, `reconnectNow`, exposes `isConnected` / `incoming`.
  - `remote/v2/` (**protocol v2**, `docs/api/wire-format.md`): `V2Messages` (payload classes incl. `Zone`,
    `ChannelInfo` and the channel pushes, `Operations` = request type + reply type, `ErrorCode`, `V2Error`, `V2Result`,
    `defaultChannelId(zoneId)` = `<zoneId>.0`), `V2Wire` (envelope JSON), `V2Client`
    (`call(op, request)` sends with a fresh `requestId` and returns the matching reply, or Timeout / ConnectionLost /
    NotConnected / Server error; `pushes` Flow for `message`), `V2ErrorMessages` (error → string resource, `isRetryable`).
  - `auth/`: `PhoneAuth` / `FirebasePhoneAuth` (SMS code via Firebase, as a Flow of events), `InputRules` (+91 number,
    username rules), `SessionManager` (connects only while started + signed in; `tokenAuth` on every connection,
    `TOKEN_INVALID` → Firebase ID token → `userAuth`, else signed out; retries; `completeSignIn`, `setUsername`,
    `logout`, `updateFcmToken`; `state` + `isReady`; `zone` from the login reply; `loginLocation` = the location
    sent at login, reused on every reconnect until the next `start()`, so the zone stays put while the app is open;
    the first login after `start()` waits up to 5 s for a fresh reading via `refreshLocation`), `SessionStore` / `DataStoreSessionStore` (token encrypted with an
    Android Keystore key, excluded from backups), `FirebaseIdTokens`.
  - `ChatRepository`: `send(channelId, text, replyTo)` (saves our message with the server's id and time), saves `message`
    pushes and FCM data (`messageFromFcmData`), `loadHistory(channelId)` (`channelHistory`: what's newer than the newest
    stored message; `ChatViewModel` calls it whenever the channel becomes readable), keeps the newest 10,000 messages,
    clears them on logout.
    `messages(channelId)` reads Room (single source of truth); duplicates are dropped by `messageId`.
  - `ChannelRepository`: `listChannels` on every login (stored via `ChannelDao.replaceZone`), channel pushes keep the
    stored list current, create / join / leave / delete / members / notifications. Old zones and removed channels
    stay stored (read-only) so their messages stay readable; cleared on logout. Also moderation: mute / unmute /
    voteMute / removeMember, and my own mute (`mutedUntil`) and removal (`removedFromChannel`) from pushes and lists.
    `ChatRepository` turns the moderation pushes into chat lines (`MessageEntity.event`, `saveEvent`).
  - `ReportRepository`: `report` of a message or a user to the operator (wire-format.md "Reports"; Play requires it).
    Account deletion is `SessionManager.deleteAccount()` (signs out once the server confirms), started from the
    channel list's ⋮ menu via `SessionViewModel.deleteAccount`. `screens/Legal.kt`: the public page URLs
    (`shoutboxapp.com/privacy`, `/terms`) and the login screen's "by continuing you agree" notice.
  - `BlockRepository`: the personal block list (app-only, open-questions #12), stored in Room; `MessageDao.latest`
    leaves blocked senders out in SQL, so the chat updates at once. Can't block yourself; cleared on logout.
  - `ChannelAccess.kt`: `channelAccess(channelId, channel, currentZone)` = can send, or why not.
  - `FcmTokenRepository`: the FCM token (`ensure()` retries with backoff and a per-attempt timeout via
    `data/Retry.kt`; `onNewToken` from `PushNotificationService`). `location/LocationRepository`: last known location.
  - `local/AppDatabase`: one Room DB, file `notification_database`, v8: `messages` (`MessageEntity`, primary key
    `messageId`), `zones` (`ZoneEntity`) and `channels` (`ChannelEntity`, `removed` set once deleted/expired/gone), `blocked_users` (`BlockedUserEntity`).
    Migration 3→4 dropped the v1 tables; 4→5 added zones and channels and dropped the old "nearby" messages; 5→6 added `blocked_users`;
    6→7 added `channels.mutedUntil` / `removedFromChannel` and `messages.event` / `eventUntil`; 7→8 the reply quote
    (`messages.replyToSenderId` / `replyToSenderUsername` / `replyToText`).
- `location/LocationProvider`: reads location (never requests permission).
- `PushNotificationService` (`@AndroidEntryPoint`): new FCM token → `FcmTokenRepository`. The server sends only grouped
  notification pushes now (wire-format "FCM notification", open-questions #28), shown by Android itself (channel and
  icon set in the manifest); the app doesn't build notifications. A data push (`type: "message"`, older servers) is
  still saved via `ChatRepository.saveFromFcm` (ignored while logged out). Its data (`channelId`, `channelName`, no `type`) comes back as
  the tap's intent extras.
- `NetworkMonitor` (`@Singleton`): `isOnline` StateFlow from Android's default network. `SessionViewModel` turns it
  and `session.isReady` into `connection` (`data/ConnectionStatus`), shown by `screens/ConnectionBanner` on the list
  and chat screens; network back after a loss → `SessionManager.restartConnection()` (`FrameTransport.restart`: a
  fresh socket, since the old one may look open but be dead).
- Tests (JVM): `data/RetryTest.kt` (uses kotlinx-coroutines-test virtual time), `data/remote/v2/` (`V2WireTest`: every
  example in wire-format.md; `V2ClientTest`; `V2ErrorMessagesTest`), `data/auth/SessionManagerTest`,
  `data/auth/InputRulesTest`, `data/ChatRepositoryTest`, `data/ChannelRepositoryTest`, `data/BlockRepositoryTest`, `data/ChannelAccessTest`,
  `viewmodels/ChannelListStateTest`. Shared fakes: `data/remote/FakeTransport`,
  `data/auth/FakeAuth.kt`.
- Instrumented tests (`app/src/androidTest`, `./gradlew connectedAndroidTest`): `AppFlowsTest` runs the main flows
  through the real MainActivity in `HiltTestApplication` (`HiltTestRunner`); `testing/TestModules.kt` swaps in
  `FakeServer` (the v2 protocol in memory), an in-memory database, fake Firebase sign-in, `TestSetup.storedSession`
  and a fixed `LocationSource` (`di/LocationModule` binds the real `LocationProvider`). The debug build can't be
  installed over the release build (other signing key): uninstall the release app from the test device first.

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
