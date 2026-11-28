# Shoutbox Android: Roadmap

What we're building, in order. Tick boxes as work lands on `main`.
Session-by-session notes go in [PROGRESS.md](PROGRESS.md).
Backend contract: [api/backend-spec.md](api/backend-spec.md) · gaps: [api/open-questions.md](api/open-questions.md)

Status key: `todo` · `in progress` · `blocked (reason)` · `done`

---

## M1: Foundation cleanup (status: todo)
Make the existing app a safe base before adding features. No backend dependency.

- [ ] Move keystore path and passwords out of `app/build.gradle.kts` into `local.properties` (and rotate them)
- [ ] Add a real `release` signing config (currently release is signed with the `debug` config)
- [ ] Server URL comes from `BuildConfig`, set per build type (debug → `10.0.2.2`, release → prod)
- [ ] Add Hilt (dependency injection) so ViewModels and repositories are created properly and survive rotation
- [ ] One Room database (merge `app_database` / `notification_database` / `name_database`), built once
- [ ] Move WebSocket code out of `ShoutsViewModel` into a `ShoutboxSocket` / repository class
- [ ] Build and parse JSON with kotlinx.serialization (no hand-built strings)
- [ ] Fix chat history duplication (replace the list from Room, don't append)
- [ ] Remove dead code (old TCP chat, unused workers/services, `ExperimentScreen`, `SharedPreferenceStore`, `AppNavigation.kt`)
- [ ] Remove `runBlocking` from `MainActivity`
- [ ] Reconnect with backoff instead of immediately

## M2: Backend API v2 client (status: blocked: open-questions 1–5)
- [ ] Kotlin data classes for every request, response and push (from the agreed wire format)
- [ ] Socket layer: connect, send request, match response by request id, surface server pushes as a Flow
- [ ] Error-code mapping to user-facing messages
- [ ] Unit tests for JSON (de)serialization against sample payloads in `docs/api/samples/`

## M3: Auth (status: blocked: open-question 4)
- [ ] Google Sign-In via Credential Manager → ID token
- [ ] `userAuth` on first launch; store access token securely (EncryptedSharedPreferences / DataStore)
- [ ] Token-auth on every reconnect; handle invalid or expired token → back to sign-in
- [ ] Register FCM token with the backend
- [ ] Replace old name screen with the sign-in + username flow

## M4: Zones & channels (status: blocked: open-questions 6–11)
- [ ] Show current zone name in the top bar
- [ ] Channel list screen (default channel + custom channels, member counts)
- [ ] Create channel (name input; handle "out of zone", 2-channel limit)
- [ ] Join / leave channel
- [ ] Delete channel (creator only)
- [ ] Members list
- [ ] Per-channel chat screen; Room stores messages by `channelID`
- [ ] Handle channel expiry / deletion / creator promotion events
- [ ] Location updates when the user changes zone

## M5: Replies (status: blocked: open-questions 2, 3, 18)
- [ ] Reply to a message (long-press → reply); send `replyOf`
- [ ] Show the parent message quoted above a reply

## M6: Blocking & moderation (status: blocked: open-questions 12–15)
- [ ] Creator: block a user in a custom channel (30 min)
- [ ] Anyone: vote to block in the default channel
- [ ] Muted state: disable input and show time remaining
- [ ] (If wanted) personal block: hide a user's messages locally

## M7: Notifications & polish (status: todo)
- [ ] FCM payload → saved to Room under the right channel → notification opens that channel
- [ ] Connection status indicator
- [ ] Instrumented UI tests for the main flows
