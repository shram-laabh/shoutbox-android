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
- [x] **Owner action:** update Android Studio to the current version (2026-12-25: 2026.2.3 Patch 1, Apple-silicon build).

## M2: Backend API v2 client (status: done 2026-12-23; `data/remote/v2/`, not used by the app until M3)
- [x] Kotlin data classes for every request, response and push (from the agreed wire format)
- [x] Socket layer: connect, send request, match response by request id, surface server pushes as a Flow
- [x] Error-code mapping to user-facing messages
- [x] Unit tests for JSON (de)serialization against the examples in `docs/api/wire-format.md`

## M3: Auth + app on v2 (status: done 2026-12-24; PRs #58 M3a login session, #59 M3b screens, M3c chat on v2 + v1 removed)
Login is by **mobile number + OTP via Firebase Phone Auth** (decided 2026-12-20; replaces the earlier Google Sign-In plan).
The app now runs entirely on protocol v2 (`/v2/ws`); v1 code is gone (the v1 server endpoint stays up for old installs).
- [x] **Owner action:** in Firebase, enable Phone sign-in + Blaze plan, add SHA-1/SHA-256 fingerprints (debug + release keystore),
  enable Play Integrity API (Cloud project `shoutbox-ba578`), set the SMS region policy to allow India only, add test phone numbers
- [x] **Required before login ships:** backend serves encrypted WebSockets (BB-9: Caddy on `shoutboxapp.com`, backend
  PR #65, deployed 2026-12-21) and the release `WS_URL` is `wss://shoutboxapp.com/ws` (app PR #49). Verified: release
  build on the emulator connects to production over `wss://`.
- [x] *(M3b)* Add the Firebase Auth library; phone number entry screen (India only: fixed +91, 10-digit number) → `verifyPhoneNumber`
- [x] *(M3b)* OTP entry screen: verify code, resend with 60 s cooldown, handle wrong/expired code; instant verification /
  SMS read by Firebase itself
- [x] *(M3b)* Get the Firebase ID token and send it to the backend in `userAuth`
- [x] *(M3a)* `userAuth` after the first sign-in; access token stored encrypted (DataStore + Android Keystore key,
  excluded from backups)
- [x] *(M3a)* Send `updateFcmToken` when Firebase issues a new FCM token
- [x] *(M3a)* `tokenAuth` on every reconnect; invalid or expired token → silently get a fresh Firebase ID token and redo
  `userAuth`; only if that fails → signed out (phone screen)
- [x] *(M3a)* Log out: backend `logout` revokes the token, app forgets it, Firebase sign-out (button in the chat top bar since M3b)
- [x] *(M3b)* Username screen after first login (`setUsername`): 4–20 letters/digits/`_`, "can't be changed later" warning,
  handle `USERNAME_TAKEN` / `USERNAME_INVALID`
- [x] *(M3b)* Replace old name screen with the phone + OTP + username flow
- [x] *(M3c)* Chat over v2 (`sendMessage`, `message` push, dedupe by `messageId`); remove v1 (`Protocol`, v1 socket,
  `ShoutRepository`), `NameRepository`, `LegacyDataImporter`; Room v4 replaces `notification_table` / `name_table`
  with `messages` (old v1 messages are dropped)

## M4: Zones & channels (status: done 2026-12-24; open-questions 6–11 decided 2026-12-24)
One PR per step. Contract: `api/wire-format.md` ("Zones", "Channels").
- [x] **M4a** Wire format for zones and channels (`api/wire-format.md`)
- [x] **M4b (backend)** Zones: H3 resolution 7 + defined zones table, zone at login (with the ~100 m border rule),
  default channel per zone, `sendMessage` / `message` by channel instead of `"nearby"`
- [x] **M4c (backend)** Custom channels: `listChannels`, `createChannel`, `joinChannel`, `leaveChannel` (creator
  promotion), `deleteChannel`, `channelMembers`, `setChannelNotifications`, 4-hour expiry, channel pushes; zone change
  drops the old zone's custom channels; FCM only for channels with notifications on, with `channelName`
- [x] **M4d (app)** Data layer: v2 classes for the new operations and pushes; Room: channels and zones tables, messages
  by `channelId`, cap 1,000 → 10,000; `ChannelRepository`; chat sends to the zone's default channel until M4e
- [x] **M4e (app)** Channel list screen (zone name in the top bar, default channel first, member counts, live
  updates); per-channel chat screen; old zones and removed channels read-only
- [x] **M4f (app)** Create channel (name rules, errors), join / leave, delete (creator only), members list
  (custom channels; a count for the default channel), notification switch per channel
- [x] **M4g (app)** Notification tap opens that channel (M7); end-to-end test on two emulators (backend PR #74,
  deployed 2026-12-24: the notification push carries `channelId`/`channelName`)

## M5: Replies (status: done and tested 2026-12-24; open-questions #3 decided 2026-12-24)
- [x] Reply to a message (long-press → reply); send `replyOf`; `REPLY_NOT_FOUND` → "too old to reply to"
- [x] Show the quote (`replyTo`, from the server) above a reply; tap it to jump to the original if it's on the phone

## M6: Blocking & moderation (status: done and tested 2026-12-24; open-questions 12–15, 19, 23 decided 2026-12-24)
- [x] **M6a (app)** Personal block, app-only: block from a message or the members list, hide their messages
  everywhere, Settings → Blocked users to unblock (#12)
- [x] **M6b (backend + contract)** Specify mute, unmute, vote and remove in `api/wire-format.md`; backend: creator
  mute/unmute, default-channel vote (one per voter, same zone, 5 votes in 10 min, per zone), `mutedUntil` separate
  from `joinedAt` with the join-time penalty, `MUTED` error, `muted` push and the channel announcement, remove a
  member (can't rejoin while the channel exists) (#13–15, #19, #23)
- [x] **M6c (app)** Mute, unmute, vote and remove in the members list and on messages; muted state: input replaced
  by "muted until …", back by itself; mute/unmute/removed lines in the chat; "muted" mark in the members list

## M7: Notifications & polish (status: done and tested 2026-12-24)
- [x] Close the connection while the app is in the background, so the server sends FCM pushes (an open connection got
  the messages silently, without a notification)
- [x] FCM data push → saved to Room (ignored while logged out); Android shows the notification push itself in the
  "Messages" channel with a monochrome icon; tapping it opens the app on the chat
- [x] Open the right channel from a notification (M4g)
- [x] Backend BB-13: logout must stop pushes to that phone (backend PR #71, deployed 2026-12-24)
- [x] Test with two accounts: a message sent while the other phone is in the background shows a notification
- [x] Drop duplicates by `messageId` when a message arrives over both WebSocket and FCM (M3c: `messages` table keyed by
  `messageId`, insert-or-ignore)

## M8: Message history (status: done 2026-12-24; open-questions #3)
- [x] **M8a (contract)** `channelHistory`, `replyTo` and `REPLY_NOT_FOUND` in `api/wire-format.md`
- [x] **M8b (backend)** Keep the last 24 hours, up to 200 messages per channel (stored, deleted with the channel);
  `channelHistory`; `replyTo` copied into replies (also in FCM data); `REPLY_NOT_FOUND`
- [x] **M8c (app)** Ask for messages newer than the newest one when a channel is opened or joined, and after a
  reconnect while it's open
- [x] Connection status indicator (2026-12-24: banner on the list and chat; fresh connection when the network returns)
- [x] Instrumented UI tests for the main flows (2026-12-24: `AppFlowsTest` against a fake server; replaced the v1 test)

## Release: republish on Google Play (status: in progress)
The old Play developer account was **closed for inactivity on 2026-06-21** (it can't be reopened); Shoutbox is not on Play.
- [x] **Owner action:** create a new Play developer account (2026-12-25: personal account; identity verification pending)
- [x] Target Android 16 (API 36), required for new apps and updates from 2026-08-31 (2026-12-25)
- [x] Privacy policy (2026-12-25: `docs/legal/privacy-policy.md`, published at `shoutboxapp.com/privacy`) and
  unused permissions removed (background location, boot, Wi-Fi state, wake lock)
- [x] **Account deletion** (Play requires it for apps with accounts; 2026-12-25): backend `deleteAccount`, in-app
  "Delete account" (channel list ⋮), and `shoutboxapp.com/delete-account` (requests the operator confirms)
- [x] **Reporting** (Play's user-generated content policy; 2026-12-25): `report` on a message or a member, with
  "also block"; reviewed with `shoutbox-bin admin reports`
- [x] **Terms of use** and the policy as public pages (2026-12-25): `shoutboxapp.com/privacy`, `/terms`, `/delete-account`
  served by the backend; the login screen links them ("by continuing you agree"); the ⋮ menu links them too
- [x] After deploy: checked the pages and in-app deletion and reporting against production (2026-12-25)
- [x] Test on an Android 16 (API 36) emulator (2026-12-25: `Pixel_7_Pro` AVD; instrumented tests and the release app)

**What's left, in order** (noted 2026-12-25):
- [ ] **Owner action:** wait for the developer account's identity verification
- [ ] New upload key: make a fresh keystore for the new app (the old key's passwords are in git history, see M1),
  keep its passwords outside the repo, and point `local.properties` at it
- [ ] Check the report sent on 2026-12-25 shows in `shoutbox-bin admin reports` (needs the server shell)
- [ ] Create the app in Play Console and upload the signed AAB (`./gradlew bundleRelease`) to a closed test
- [ ] Check whether the app ID `com.shoutboxapp.shoutbox` can be reused (the first upload tells: an ID the closed account
  ever used stays reserved); if not, change `applicationId` (e.g. `com.shoutboxapp.android`), register the new ID as an
  Android app in Firebase, and replace `app/google-services.json`
- [ ] Add the new account's **App signing key** SHA-1/SHA-256 (Play Console → App signing) to Firebase, or phone login
  fails for Play installs
- [ ] Play Console: privacy policy URL `https://shoutboxapp.com/privacy`, account deletion URL
  `https://shoutboxapp.com/delete-account`, Data safety (answers follow `docs/legal/privacy-policy.md`), content
  rating, target audience 18+, ads: none
- [ ] Run the closed test Google requires for new personal accounts: at least 12 testers opted in for 14 days in a
  row, then apply for production access
- [ ] Production release

## Running the service (owner, from launch on)
Promises made on the public pages; commands in the backend README, "Operator commands".
- Check reports every day (`admin reports`): the terms say we aim to act within 24 hours.
- Handle web deletion requests within 7 days (`admin deletion-requests`): confirm the number is the person's own
  (an SMS or a call to it) before `admin delete-account <number> <request>`.
- If what the app collects changes: update the privacy page (backend `web/pages/privacy.html`),
  `docs/legal/privacy-policy.md` and the Play Data safety form together.

## Backend: security and capacity (reviewed 2026-12-25)
From a review of the backend's architecture and bottlenecks (backend `ARCHITECTURE.md`). Suggested order: the two
very small ones (port 8080, encode once) as one PR, then the send limit, then capacity.

**Security and safety, before launch**
- [x] **Send limit** (2026-12-25, open-questions #27): a burst of 5 messages, then 1 a second per user over all
  channels; beyond it `RATE_LIMITED` ("You're sending messages too fast…", the text stays). Backend PR `send-limit.main`
  (also adds the alert ShoutboxFlooding: import it into Grafana again)
- [x] **`/metrics` is public**: fixed 2026-12-25 (backend PR #79). Metrics are on port 2112 inside the Docker network
  only; `https://shoutboxapp.com/metrics` now answers 404, `/healthz` answers "ok"
- [ ] **Port 8080 is open to the internet without TLS** (`http://shoutboxapp.com:8080` answers, checked 2026-12-25),
  bypassing Caddy. It was kept for old builds using `ws://<ip>:8080`; none are installed now. Stop publishing it in
  `docker-compose.prod.yml` and make the deploy's health check go through Caddy
- [ ] **Remove the old v1 server** (`/ws` still answers): `clientmgmt`, `notificationdb`, the v1 tests, and CI's
  "run the application in the background" step, whose `go test ./...` runs those tests against a running server
- [ ] **Owner: backups.** None found in the repo. Check on the server; copy `sqlite-data/` somewhere else daily
  (accounts, channels and reports are only there)

**Capacity, before real growth**
- [x] **Push fan-out** (2026-12-25, open-questions #28): one notification per channel (each replaces the last), at
  most one every 2 minutes per person ("4 new messages · asha_k: …"), and no more data push: half the FCM requests
  and far fewer buzzes. Backend PR `push-grouping.main`; no app change needed
- [ ] **"Nearby" walks every user** for every message (`channelUsers`, offline and long-gone ones too): keep a list
  of users per zone
- [ ] **The same message is encoded to JSON once per recipient** (`deliver` → `enqueue`): encode once, send the same
  bytes
- [ ] **Reconnect rush after each deploy:** every app reconnects at once, and each login writes to the database
  several times. App: a random extra delay before reconnecting; backend: fewer writes per login
- [ ] **Deploy glitch** (discussed 2026-12-26, to revisit): each deploy disconnects everyone for about 10–20 s
  (`docker-compose down` stops Caddy too, and the app's retry waits grow 1, 2, 4, 8, 16 s). Planned fixes, small:
  1. Backend: `docker-compose up -d` without `down`, so only changed containers restart (Caddy stays up).
  2. Backend: `lb_try_duration 15s` in the Caddyfile's `reverse_proxy`: Caddy holds reconnecting phones until the new
     app is up, instead of refusing them.
  3. App: after a "going away" close (the server's shutdown), retry after a random 0.5–3 s, not the growing backoff
     (also spreads the reconnect rush).
  4. App: show "Connecting…" only after about 3 s without a connection.
  Together: a 1–3 s gap users rarely see. Later: sends retry by themselves (needs `clientMessageId`, open-questions
  #20). True zero downtime needs moving in-memory state between processes: Stage 2 work (`docs/SCALING.md`)
- [x] **Monitoring dashboard and alerts** (2026-12-25, backend PR #79): Grafana Cloud free plan. The Alloy agent on the
  server sends the app's metrics and the server's CPU, memory, disk and network every 30 s. The dashboard "Shoutbox
  backend" and 13 email alerts (server down, errors, message log, pushes, disk, memory, CPU, new reports, waiting
  deletion requests) are imported. Setup and what each alert means: backend `monitoring/README.md`
- [ ] **Owner, optional:** Grafana Synthetics HTTP check of `https://shoutboxapp.com/healthz` from near India (catches
  DNS, the HTTPS certificate and Caddy, which the agent can't see)
- [x] **Every message waited for the disk** (one transaction each, on the only connection): fixed 2026-12-25 by the
  message log (backend PR #78; memory first, SQLite in batches every 200 ms, clean shutdown on deploy)

## Later (not needed for launch)
- [x] **Zone editor** (2026-12-26, open-questions #29): defined zones made on a map at `/admin/zones` (search,
  OpenStreetMap outline, draw, paint, margin ring), in use without a restart; backend branch `zone-editor.main`
- Scaling beyond one server: notes only, not planned (`docs/SCALING.md`); first see how the product does
- [ ] Backend: store location less precisely (round the stored coordinates; only the zone is needed after login)
- [ ] `clientMessageId`, so a retried send isn't stored twice (open-questions #20)
- [ ] **Owner:** turn on the zone editor: GitHub secret `ADMIN_TOKEN` (backend README "Zone editor"), then add the
  first campuses at `shoutboxapp.com/admin/zones`
- [ ] Indoor GPS and small defined zones (open-questions #21; the zone editor's margin ring helps)
- [ ] **Sub-zones** (owner to decide first; idea from 2026-12-26). Example: BITS Pilani as the zone (the top bar
  shows "BITS Pilani", one campus channel), with hostels inside it as sub-zones, each with its own channel.
  - **Idea so far:**
    - each hostel's cells are drawn inside the campus in the zone editor;
    - each hostel gets one permanent channel, listed under the campus channel;
    - the channels never expire and have no creator; moderation is a vote to mute, like the campus channel;
    - hostels don't overlap each other.
  - **Open:**
    - who can post in a hostel channel: anyone on campus, or only people located in that hostel? Indoor GPS is often
      30–100 m off, and hostels are close together;
    - who is a member and gets its notifications: added at login to the hostel you're in, join by choice, or
      membership by location only;
    - whether more than two levels are ever needed.
  - **Needs:**
    - backend: sub-zone tables, a check that they lie inside the parent, the editor, channel list, delivery;
    - contract: a new channel kind;
    - app: the channel list shows the hostel channels.
- [ ] Place names for default zones, "Connaught Place" instead of "Nearby" (open-questions #22; check the cost)
- [ ] `channel_vector` holds two different times in one field (open-questions #19, backend)
- [ ] Report dialog: its reason rows, note field and "Also block" row don't show their test tags to UI Automator
  (Compose tests see them); only matters for scripted checks on a device
