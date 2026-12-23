# Shoutbox Android: Roadmap

What we're building, in order. Tick boxes as work lands on `main`.
Session-by-session notes go in [PROGRESS.md](PROGRESS.md).
Backend contract: [api/backend-spec.md](api/backend-spec.md) · gaps: [api/open-questions.md](api/open-questions.md)

Status key: `todo` · `in progress` · `blocked (reason)` · `done`

---

## M1: Foundation cleanup (status: done, merged 2026-12-20 in PR #40; owner action below still open)
Make the existing app a safe base before adding features. No backend dependency.

- [x] Move keystore path and passwords out of `app/build.gradle.kts` into `local.properties`
- [ ] **Owner action:** change the keystore/key passwords (the old ones are still in git history)
- [x] Add a real `release` signing config (same key as before; debug now uses the standard debug key)
- [x] Server URL comes from `BuildConfig.WS_URL`, set per build type (debug → `10.0.2.2`, release → prod)
- [x] Add Hilt (dependency injection) so ViewModels and repositories are created properly and survive rotation
- [x] One Room database (`AppDatabase`, migration 2→3; `LegacyDataImporter` copies the old name)
- [x] Move WebSocket code out of `ShoutsViewModel` into `ShoutboxSocket` + `ShoutRepository`
- [x] Build and parse JSON with kotlinx.serialization (no hand-built strings)
- [x] Fix chat history duplication (Room is the single source of truth)
- [x] Remove dead code (old TCP chat, unused workers/services, `ExperimentScreen`, `SharedPreferenceStore`, `AppNavigation.kt`)
- [x] Remove `runBlocking` from `MainActivity`
- [x] Reconnect with backoff (1s → 30s) instead of immediately

## M1.5: Toolchain upgrade (status: done 2026-12-22)
- [x] Upgrade AGP 8.1 / Kotlin 1.8.10 / Gradle 8.0 to current versions (Kotlin 2.x + Compose compiler plugin).
  Several libraries are pinned to old versions because of Kotlin 1.8 (kotlinx-serialization 1.5.1, Hilt 2.46.1),
  and current Firebase / auth libraries (phone + OTP login, M3) will likely need a newer toolchain.
  Done: AGP 9.5.3, Gradle 9.9.4, Kotlin 2.4.21 (Hilt doesn't read Kotlin 2.5 yet), KSP 2.3.16, Hilt 2.61 on KSP (kapt
  removed), Room 2.8.5, kotlinx-serialization 1.13.0, coroutines 1.11.0. Compose BOM, AndroidX, Firebase BOM and
  targetSdk unchanged (separate update).
- [ ] **Owner action:** update Android Studio to the current version (2022.3 can't sync AGP 9).

## M2: Backend API v2 client (status: ready to start; format in `api/wire-format.md`; backend endpoint `/v2/ws` built in
shoutbox-backend `wire-format-v2.main`)
- [ ] Kotlin data classes for every request, response and push (from the agreed wire format)
- [ ] Socket layer: connect, send request, match response by request id, surface server pushes as a Flow
- [ ] Error-code mapping to user-facing messages
- [ ] Unit tests for JSON (de)serialization against the examples in `docs/api/wire-format.md`

## M3: Auth (status: decided, see `api/wire-format.md`; needs the M2 socket layer and the backend's v2 login)
Login is by **mobile number + OTP via Firebase Phone Auth** (decided 2026-12-20; replaces the earlier Google Sign-In plan).
- [x] **Owner action:** in Firebase, enable Phone sign-in + Blaze plan, add SHA-1/SHA-256 fingerprints (debug + release keystore),
  enable Play Integrity API (Cloud project `shoutbox-ba578`), set the SMS region policy to allow India only, add test phone numbers
- [x] **Required before login ships:** backend serves encrypted WebSockets (BB-9: Caddy on `shoutboxapp.com`, backend
  PR #65, deployed 2026-12-21) and the release `WS_URL` is `wss://shoutboxapp.com/ws` (app PR #49). Verified: release
  build on the emulator connects to production over `wss://`.
- [ ] Add the Firebase Auth library; phone number entry screen (India only: fixed +91, 10-digit number) → `verifyPhoneNumber`
- [ ] OTP entry screen: verify code, resend with cooldown, handle wrong/expired code; auto-fill / instant verification
- [ ] Get the Firebase ID token and send it to the backend in `userAuth`
- [ ] `userAuth` on first launch; store access token securely (EncryptedSharedPreferences / DataStore)
- [ ] Send `updateFcmToken` when Firebase issues a new FCM token
- [ ] `tokenAuth` on every reconnect; handle invalid or expired token → silently get a fresh Firebase ID token and redo
  `userAuth`; only if that fails → back to the phone screen
- [ ] Log out: clear the access token, Firebase sign-out (backend revoke, if it adds one)
- [ ] Username screen after first login (`setUsername`): 4–20 letters/digits/`_`, "can't be changed later" warning,
  handle `USERNAME_TAKEN` / `USERNAME_INVALID`
- [ ] Replace old name screen with the phone + OTP + username flow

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

## M5: Replies (status: todo; needs M2 + M4)
- [ ] Reply to a message (long-press → reply); send `replyOf`
- [ ] Show the parent message quoted above a reply (parent not received → decide on a snippet, open-questions #3)

## M6: Blocking & moderation (status: blocked: open-questions 12–15)
- [ ] Creator: block a user in a custom channel (30 min)
- [ ] Anyone: vote to block in the default channel
- [ ] Muted state: disable input and show time remaining
- [ ] (If wanted) personal block: hide a user's messages locally

## M7: Notifications & polish (status: todo)
- [ ] FCM payload → saved to Room under the right channel → notification opens that channel
- [ ] Drop duplicates by `messageId` when a message arrives over both WebSocket and FCM

## M8: Message history (status: later priority; decided in open-questions #3)
- [ ] Backend keeps the last 24 hours, up to 200 messages per channel; deletes older ones
- [ ] Specify the history request in `api/wire-format.md`
- [ ] App asks for messages newer than its newest one when it opens or joins a channel
- [ ] Connection status indicator
- [ ] Instrumented UI tests for the main flows

## Release: republish on Google Play (status: todo)
The old Play developer account was **closed for inactivity on 2026-06-21**; Shoutbox is not on Play.
- [ ] **Owner action:** create a new Play developer account (new registration fee)
- [ ] Check whether the app ID `com.shoutboxapp.shoutbox` can be reused; if not, change `applicationId`, register the new
  ID as an Android app in Firebase, and replace `app/google-services.json`
- [ ] Run the closed test Google requires for new personal accounts (check current tester count and duration)
- [ ] Add the new account's **App signing key** SHA-1/SHA-256 (Play Console → App signing) to Firebase, or phone login
  fails for Play installs
