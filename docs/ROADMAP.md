# Shoutbox Android: Roadmap

What we're building, in order. Tick boxes as work lands on `main`.
Session-by-session notes go in [PROGRESS.md](PROGRESS.md).
Backend contract: [api/backend-spec.md](api/backend-spec.md) · gaps: [api/open-questions.md](api/open-questions.md)

Status key: `todo` · `in progress` · `blocked (reason)` · `done`

---

## M1: Foundation cleanup (status: done on branch `m1-foundation`, awaiting merge)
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

## M1.5: Toolchain upgrade (status: todo, recommended before M2/M3)
- [ ] Upgrade AGP 8.1 / Kotlin 1.8.10 / Gradle 8.0 to current versions (Kotlin 2.x + Compose compiler plugin).
  Several libraries are pinned to old versions because of Kotlin 1.8 (kotlinx-serialization 1.5.1, Hilt 2.46.1),
  and current Firebase / auth libraries (phone + OTP login, M3) will likely need a newer toolchain.

## M2: Backend API v2 client (status: blocked: open-questions 1–5)
- [ ] Kotlin data classes for every request, response and push (from the agreed wire format)
- [ ] Socket layer: connect, send request, match response by request id, surface server pushes as a Flow
- [ ] Error-code mapping to user-facing messages
- [ ] Unit tests for JSON (de)serialization against sample payloads in `docs/api/samples/`

## M3: Auth (status: blocked: open-question 4)
Login is by **mobile number + OTP via Firebase Phone Auth** (decided 2026-12-20; replaces the earlier Google Sign-In plan).
- [ ] **Owner action:** in Firebase, enable Phone sign-in + Blaze plan, add SHA-1/SHA-256 fingerprints, enable Play Integrity,
  set the SMS region policy to allow India only, add test phone numbers
- [ ] Add the Firebase Auth library; phone number entry screen (India only: fixed +91, 10-digit number) → `verifyPhoneNumber`
- [ ] OTP entry screen: verify code, resend with cooldown, handle wrong/expired code; auto-fill / instant verification
- [ ] Get the Firebase ID token and send it to the backend in `userAuth`
- [ ] `userAuth` on first launch; store access token securely (EncryptedSharedPreferences / DataStore)
- [ ] Token-auth on every reconnect; handle invalid or expired token → back to sign-in
- [ ] Register FCM token with the backend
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
