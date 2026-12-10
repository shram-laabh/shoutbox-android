# Shoutbox Android: Roadmap

What we're building, in order. Tick boxes as work lands on `main`.
Session-by-session notes go in [PROGRESS.md](PROGRESS.md).
Backend contract: [api/backend-spec.md](api/backend-spec.md) · gaps: [api/open-questions.md](api/open-questions.md)

Status key: `todo` · `in progress` · `blocked (reason)` · `done`

Order: **Phase 0** (get the current app live again) → **Phase 1** (harden) → **Phase 2** (M2–M7, the v2 app).
Backend bugs found from the app side live in [api/backend-bugs.md](api/backend-bugs.md).

## Pending owner items (parked, not blocking development)
- [ ] **Change the keystore/key passwords.** They are public: `shoutbox-android` is a public repo and the
  passwords are in `app/build.gradle.kts` on `main` (commit `4ddd971`) until #40 merges, and in history
  forever. The `.jks` file itself was never committed. Steps: back up the `.jks`, `keytool -storepasswd`
  (and `-keypasswd` if supported), update `local.properties`, then check the release is signed with the
  same certificate. Never generate a new key: existing installs couldn't update.
- [ ] **Google Play account status** (may be suspended). Decides how releases are distributed; until it
  is known, Phase 0's release step is "build + test the release APK" only. Also check whether Play App
  Signing is enabled (then the keystore is only an upload key and can be reset via Google).
- [ ] Turn on GitHub secret scanning + push protection for both repos.

---

## Phase 0: Live again on the hosted server (status: in progress)
Goal: a new user installs the app, shouts, and nearby users receive it, on `103.160.145.251`.

- [x] Restore the backend on the new server (same IP; CI secrets `SERVER_IP` / `SERVER_USER` / `SSH_PRIVATE_KEY`)
- [x] App: retry the FCM token fetch; tell the user instead of silently dropping shouts (#42, in `m1-foundation`)
- [ ] Backend: BB-1 + BB-2 (first-registration drop, duplicates): shoutbox-backend#62; merge = auto-deploy
- [ ] Merge app PRs: #40 (`m1-foundation`: M1 + #42) → `main`; #43 (backend bug list). Close #41 (mock server, parked)
- [ ] End-to-end test with the **release** build on two devices against the live server: first-time user's
  first shout, two users see each other, push notification to a closed app, recovery after server restart
- [ ] Bump version (10 / 1.9) and build the release APK
- [ ] Distribute (blocked: Play account status, see pending items)

## Phase 1: Harden (status: todo)
- [ ] Domain name + `wss://` instead of `ws://IP` (server moves no longer need an app release; Traefik has ACME)
- [ ] M1.5 toolchain upgrade (below)
- [ ] Tests M1 skipped: Room migration 2→3, `LegacyDataImporter`, socket backoff, `ShoutRepository`
- [ ] App: keep the typed shout when sending fails (it is cleared today)
- [ ] App: handle `onNewToken` (FCM token rotation) so the server gets the new token
- [ ] Backend: BB-4, BB-6, BB-7, BB-8 and the High items in the backend's `CONCURRENCY.md`

## Phase 2: v2 app (M2–M7 below; blocked on backend answers in open-questions 1–18)

---

## M1: Foundation cleanup (status: done on branch `m1-foundation`, awaiting merge)
Make the existing app a safe base before adding features. No backend dependency.

- [x] Move keystore path and passwords out of `app/build.gradle.kts` into `local.properties`
- [ ] **Owner action:** change the keystore/key passwords (parked: see *Pending owner items*)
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
  and Credential Manager (Google Sign-In, M3) will likely need a newer toolchain.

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
