# Progress Log

Newest entry first. Add one at the end of every work session:
what was done, what's next, and any open questions or decisions.

---

## 2026-12-26: zone editor
**Done**
- Zone editor (open-questions #29), backend branch `zone-editor.main`:
  - a map page at `/admin/zones`: search a place (OpenStreetMap), "Fill its outline", draw an outline or paint cells
    (8 · ~1 km to 12 · ~20 m), margin ring, other zones shown with their names, overlaps red and refused;
  - API `/admin/api/zones` (list, define, change, retire), with the `ADMIN_TOKEN` Bearer token;
  - changes are in use without a restart (the zone map is swapped);
  - retired zones keep their id, so their channels stay readable;
  - overlap checks no longer go through every cell;
  - Leaflet and h3-js are served by the backend itself;
  - the deploy writes the token from the GitHub secret.
- Checks:
  - backend tests pass (`./wsv2`, `./web`, `./pushnotif` with -race);
  - tried locally in Chrome: the IIT Delhi outline gave 109 cells, saved as d1; a cell inside it turned red and
    disabled Save; the margin ring skipped the cell inside d1.
- No app change: the app already handles zones that appear, change or are retired between logins.

**Next:**
- Merge `zone-editor.main`.
- Owner: create a token (`openssl rand -base64 36`) and save it as the GitHub secret `ADMIN_TOKEN`, then re-run the
  deploy; its log should say "zone editor on".
- Then define the first campuses. Test with a phone: log in inside the zone and check the zone name in the top bar.

**Notes:**
- A changed zone reaches people at their next login (each time the app is opened), not while it's open.

## 2026-12-25: push grouping; send limit and port 8080 live
**Done**
- Send limit (backend #80, app #87) and port 8080 (backend #81) merged and deployed: `http://shoutboxapp.com:8080`
  no longer answers; `/healthz` and `/privacy` fine. The two merges deployed at the same time and one deploy failed:
  backend branch `deploy-one-at-a-time.main` makes deploys wait for each other.
- Push grouping (open-questions #28, wire-format "FCM notification"): backend branch `push-grouping.main`
  (`wsv2/notices.go`, tests, metric `shoutbox_pushes_held_total` on the dashboard). No app change: the channel list's
  order comes from the server and a channel loads what it missed when opened.

**Next:** merge `deploy-one-at-a-time.main` first, then `push-grouping.main`; then check on a phone with the app
closed: one notification at once, then "n new messages" two minutes later. Re-import `dashboard.json` and add the
alert ShoutboxFlooding in Grafana.

## 2026-12-25: send limit, port 8080
**Done**
- Send limit: contract (wire-format `sendMessage`, `RATE_LIMITED` with `details.retryAfter`; open-questions #27),
  backend branch `send-limit.main` (`wsv2/sendlimit.go`: 5 at once, then 1 a second per user, kept across reconnects;
  only messages that would otherwise go count; tests; alert ShoutboxFlooding), app (error code + message; the
  failed text already stays in the box). 137 unit tests pass.
- Backend branch `close-port-8080.main`: port 8080 published on the server's loopback only, so it no longer answers
  from the internet; Caddy and the deploy's health check keep working.

**Next:** merge both backend PRs, then check on production: `http://shoutboxapp.com:8080` no longer answers, 6 quick
sends give "sending too fast" on the 6th. Re-import `alerts.yml` in Grafana (14 rules). Then tick port 8080 here.

**Notes:** Play's 12-tester rule applies to personal developer accounts; an organization account needs a D-U-N-S
number and a verified website, and the change can't be undone. Starting the closed test now is the safer path.

## 2026-12-25: monitoring (Grafana Cloud)
**Done**
- Backend PR #79 (deployed): app metrics (`wsv2/metrics.go`), moved off the public port to 2112 (Docker network only),
  `/healthz`, the Grafana Alloy agent in docker-compose, the dashboard and 13 alert rules as files in `monitoring/`.
  Tried locally before merging (agent, app and a stand-in Prometheus; the down alerts fired when they should).
- Owner: Grafana Cloud free account, the three secrets, the email contact point (the address must be a member of
  the Grafana organization, so it was invited first), the default notification policy, the alert rules and the
  dashboard imported. The dashboard shows production data (2 accounts, 0 custom channels).
- Checked on production: `/metrics` answers 404, `/healthz` "ok", port 2112 not reachable from outside.

**Next:** optional outside check (Synthetics); the rest of ROADMAP "Backend: security and capacity".

## 2026-12-25: backend review, message log
**Done**
- Went through the backend's architecture and its bottlenecks with the owner.
- Backend PR #78 (deployed): messages are kept in memory (history, replies and reports read that copy) and written
  to SQLite in batches every 200 ms or 100 messages, by a separate goroutine. The server shuts down cleanly on a
  deploy, writing what's waiting. SQLite uses `synchronous=NORMAL`. On a Mac: ~10k → ~62–71k messages a second.
- Checked on production after the deploy: a fresh install as test_9991 got Thursday's message (loaded from the
  database at startup) and the one just sent.
- The other problems are in ROADMAP "Backend: security and capacity". Two were checked from outside: `/metrics` is
  public, and port 8080 answers without TLS.

**Next:** that list, starting with the small PR (`/metrics`, port 8080, encode once), then the send limit.

## 2026-12-25: everything that remains, written down
**Done:** ROADMAP now lists all that's left. "Release" has the launch steps in order (verification, a new upload
key, the report check on the server, first upload and the app ID check, the Firebase signing key, the Console
forms, the closed test). A new "Running the service" section has the daily reports and the 7-day deletion promise.
A new "Later" section has the work that isn't needed for launch.

**Next:** a new upload key, then the first upload once the account is verified.

## 2026-12-25: Google Play requirements (account deletion, reporting, terms)
Branches: `play-contract` (docs), backend `play-requirements.main`, app `play-app-requirements` (on top of
`play-contract`).

**Decided with the owner:** developer name "Shoutbox", contact `shoutboxsocial@gmail.com`, hosting not named, web
deletion requests confirmed by hand (open-questions #24–#26).

**Done**
- Contract (`wire-format.md`): `deleteAccount`, `report`, error codes `USER_NOT_FOUND` / `REPORT_LIMIT_REACHED`,
  "Web pages". Open question #16 marked decided (built in M7).
- Backend: `deleteAccount` (leaves channels with creator handover, deletes kept messages and their quotes, tokens, the
  user, the Firebase user); `report` (stored with the server's copy of the message; 20 a day; 90 days); pages
  `/`, `/privacy`, `/terms`, `/delete-account` (package `web`); operator commands `shoutbox-bin admin reports |
  deletion-requests | delete-account | delete-user | request-done` on a loopback-only port (README "Operator
  commands"). Tests pass, also with `-race`; pages and admin commands tried locally.
- App: ⋮ menu → Privacy policy, Terms of use, Delete account (confirm dialog, error shown, signs out when done);
  long-press a message → Report; members list → Report (reason, optional note, "Also block", ticked by default);
  login screen: "By continuing you agree to the Terms of use and the Privacy policy… 18 or older" with links.
  `docs/legal/privacy-policy.md` now mirrors the published page. 136 unit tests and 10 instrumented tests (Android
  16 emulator) pass.

**Checked on production after the deploy** (backend #77, app #82 and #83, all merged):
- `/`, `/privacy`, `/terms` and `/delete-account` return 200, and unknown paths 404. The operator port 8081 can't be
  reached from outside.
- Release build, Android 16 emulator, as test_9991: a report of test_9999's message (spam, a note, "Also block"
  unticked) was accepted by the server.
- Delete account worked: back at login, and signing in again with the same number asked for a username.
  The name test_9991 was free again; merachannel (test_9991 was its only member) and test_9991's "Android 16 check"
  message were gone; test_9999's message was untouched.
- Still to see on the server: the report in `shoutbox-bin admin reports` (needs the server shell).

The backend's first CI run on #77 failed: CI builds with `go build ./main.go`, which leaves out other files of
package main. Fixed by moving the operator commands into package `admincli`. Keep new code for package main in
`main.go` or in its own package.

**Next**
- Merge and deploy the backend; check the pages and in-app deletion and reporting against production.
- Owner: check reports daily (`admin reports`), handle deletion requests within 7 days (the pages promise both).
- Play Console forms (Data safety, content rating, target audience 18+, ads: none); first upload to a closed test.

## 2026-12-25: privacy policy draft
Branch `release-privacy-policy`.

**Done**
- `docs/legal/privacy-policy.md`: written from what the app and backend store (phone, username, last login location,
  24 h message history, channels and moderation, FCM token incl. message text in pushes, encrypted session; block
  list and messages only on the phone). Bracketed placeholders for the owner: name, contact email, hosting, deletion
  path, minimum age.
- Manifest: removed `ACCESS_BACKGROUND_LOCATION` (never used; Play reviews apps that ask for it and would likely
  reject this one), `RECEIVE_BOOT_COMPLETED`, `ACCESS_WIFI_STATE`, `WAKE_LOCK` (v1 leftovers; FCM adds wake lock itself).

**Found**
- Play requires **account deletion** (in the app and via a web page) for apps that create accounts. Shoutbox has none
  yet: added to the roadmap.
- The server keeps the precise location of the last login with the account; only the zone is needed. Worth reducing
  (store the zone, or round the coordinates) before release; the policy describes the current behaviour.

**Next**
- Owner fills in the placeholders; account deletion (backend, app, web page); host the policy.

## 2026-12-25: target API 36
Branch `release-target-api-36`.

**Done**
- `compileSdk` and `targetSdk` 35 → 36 (Play requires API 36 for new apps from 2026-08-31). Gradle installed SDK
  platform 36 by itself. No code needed changing (no back-press overrides, fixed orientations or edge-to-edge
  opt-outs). 131 unit tests pass; the release APK (`targetSdkVersion 36`) and the signed upload bundle
  (`./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`) build; installed over the old
  release on emulator-5554 and the channel list loads.
- On a new Android 16 emulator (`Pixel_7_Pro`, emulator-5558): all 7 instrumented tests pass; the release app signs
  in against production (test_9991), loads history and sends a message; layout fine.
- The owner created a new **personal** Play developer account (verification pending), so the 12-testers / 14-days
  closed test applies.
- Android Studio updated from 2022.3 to 2026.2.3 Patch 1 (Rabbit 3). The Mac is an **Apple M1**: the shell runs under
  Rosetta and reports x86_64 (`uname -m`), so check `sysctl -n machdep.cpu.brand_string` before picking downloads;
  start the emulator with `arch -arm64`. Unused system images (API 31/33/34, 35 google_apis) were deleted to free
  disk space (the emulator needs 12 GB free). After replacing Android Studio, run `./gradlew --stop`: an old Gradle
  daemon still points at the removed Java and AAPT2 fails to start.

**Next**
- Privacy policy draft; Play Console forms; first upload to a closed test track.

## 2026-12-24 (late night): instrumented tests
Branch `m8-instrumented-tests` (on top of `m8-connection-indicator`, PR #78: merge that first).

**Done**
- Hilt test setup: `HiltTestRunner` (the app runs in `HiltTestApplication`), and `testing/TestModules.kt` replaces the
  server (`FakeServer`: answers the v2 protocol in memory, records requests, sends pushes), the database (in-memory),
  Firebase phone sign-in and the saved login (`TestSetup.storedSession`), and the location (fixed, in Delhi).
- Production changes for it: a `location/LocationSource` interface (implemented by `LocationProvider`, bound in
  `di/LocationModule`); the username confirm button got a test tag.
- `AppFlowsTest`, 6 flows through the real MainActivity: new user signs in → username → channel list; history,
  send and receive; reply (`replyOf` sent, quote shown); blocking hides messages; a mute replaces the message box;
  creating a channel opens it. The old v1 `AppMainUiTest` is gone.
- All 7 instrumented tests (with the template `ExampleInstrumentedTest`) pass on emulator-5556, twice in a row.
  131 unit tests pass.

**Notes**
- The debug build has the same app ID as the release build but another signing key, so
  `./gradlew connectedAndroidTest` needs the release app uninstalled from that device first (and Gradle uninstalls the
  app afterwards). emulator-5556 was reinstalled with the release build and signed in again as test_9991.

**Next**
- M8 is done. Play release (owner: developer account, app ID check), open questions #16, #20, #21, #22.

## 2026-12-24 (late night): connection indicator
Branch `m8-connection-indicator`.

**Done**
- `NetworkMonitor` is now an app-wide singleton following Android's default network (`isOnline`), instead of an
  activity observer that showed a "Connecting back to Internet" toast.
- `ConnectionStatus` (online / connecting / offline) = network + server login; no internet wins, because a WebSocket
  still looks open for up to a minute after the network is gone. `SessionViewModel.connection` feeds a slim banner
  under the top bar of the channel list and the chat ("No internet…" red, "Connecting…" amber, hidden when fine).
  It replaces the "Connecting…" subtitles.
- Bug found while testing: after airplane mode the old connection looked open, so nothing could be sent for about a
  minute. Now, when the network comes back after being lost, the socket drops it and opens a fresh one
  (`FrameTransport.restart`); callbacks of a replaced client are ignored. 131 unit tests pass.

**Tested on emulator-5554 against production**
- Airplane mode on → "No internet…" banner; off → "Connecting…" for about a second, then gone; a message sent at once
  reached emulator-5556.

**Next**
- Instrumented UI tests for the main flows (rewrite the old `AppMainUiTest`).

## 2026-12-24 (late night): M5 replies
Branch `m5-replies`.

**Done**
- Room v8: `messages.replyToSenderId` / `replyToSenderUsername` / `replyToText` (the server's quote); migration 7→8
  adds the columns. Pushes, history and FCM data store the quote; my own reply is stored with the same quote, cut the
  same way (`quoteOf`: 100 characters, emoji counted as one, "…").
- Long-press any message (mine too) → Reply, wherever sending works (not while muted). A strip above the message box
  shows who and what is being answered, with ✕. The quote sits above a reply's text; tapping it scrolls to the
  original if it's on the phone. A blocked sender's quote reads "A message from someone you blocked".
- `REPLY_NOT_FOUND` → "Too old to reply to. Your text is kept." and the reply strip goes away. 130 unit tests pass.

**Tested on production**
- test_9991 replied to test_9999's "Before join one" in "History test"; both phones show the quote above "Reply one".
- Replying to a Nearby message from before the server kept messages: refused with the toast, the text stayed.

**Next**
- Roadmap left: the Play release (owner: new developer account), the connection status indicator and instrumented UI
  tests (M8 leftovers, including rewriting the old `AppMainUiTest`), open questions #16, #20, #21, #22.

## 2026-12-24 (late night): M8 history (contract, backend, app)
Docs PR #75 (contract), backend PR #76 (`m8b-history.main`, merged and deployed), app branch `m8c-history`.

**Done**
- Decided (open-questions #3): reply quotes come from the server (`replyTo`), so history comes before replies.
- Backend: every message stored for 24 hours, at most 200 per channel; `channelHistory`; `replyTo` copied into
  replies (pushes, history, FCM data); `REPLY_NOT_FOUND`.
- App: `ChatRepository.loadHistory` asks for the messages newer than the newest stored one (`MessageDao.newestMessageId`,
  event lines left out) and stores them, duplicates dropped by `messageId`. `ChatViewModel` calls it whenever the
  channel becomes readable: opened, reconnected, or just joined. 125 unit tests pass; builds succeed.

**Tested on production**
- test_9999 created "History test" and sent two messages; test_9991 opened it, joined, and saw both.
- test_9991 turned notifications off for it and closed the app; test_9999 sent "While you were away"; no notification
  arrived, and reopening the channel showed the message (from history).

**Next**
- M5 replies: long-press → Reply, send `replyOf`, show the `replyTo` quote (stored with the message), `REPLY_NOT_FOUND`.

**Notes**
- Messages sent before the backend deploy (2026-12-24 ~22:00) were never stored on the server, so they have no history.

## 2026-12-24 (night): M6b backend, M6c moderation in the app
Backend PR #75 (`m6b-moderation.main`, merged and deployed); app branch `m6c-moderation`.

**Done**
- Backend: `muteMember`, `unmuteMember`, `removeMember` (custom channel creator), `voteMute` (default channel, 5
  different voters in 10 minutes, per zone), `MUTED` with `details.mutedUntil`, the pushes, and `mutedUntil` /
  `removedFromChannel` on the channel and members. Mutes and removals are stored, so a deploy doesn't lift them.
- App, Room v7 (new columns only; migration 6→7 keeps everything):
  - `channels.mutedUntil` / `removedFromChannel` (mine);
  - `messages.event` / `eventUntil`: lines in the chat ("ravi was muted by votes until 10:01 PM", "… was unmuted",
    "… was removed"), made from the pushes; the creator, who gets no push, writes them after the reply.
- Members list: a ⋮ per member with Mute / Unmute and Remove (creator) and Block / Unblock; "muted until …" mark.
- Long-press on a message: "Vote to mute" in the area's channel, "Mute" for a custom channel's creator, plus Block.
  Each asks to confirm; a vote only says "Vote recorded."
- While muted, the message box is replaced by "You're muted here until …", and it comes back by itself when the time
  comes (the server sends nothing then). A `MUTED` reply also stores the end time, in case a push was missed.
- Removed: read-only "The channel's creator removed you…", "You were removed" in the channel list.
- Error texts for the 7 new codes. 121 unit tests pass; debug and release builds, androidTest compile.

**Tested on production (emulator-5554 test_9999 = creator of "M4g test", emulator-5556 test_9991)**
- Mute from the members list → both phones show the line, test_9991's box turns into "muted until 10:01 PM", the
  creator's list says "muted until 10:01 PM". Unmute → line, box back, test_9991's message arrives.
- Remove → "test_9991 was removed" for the creator (1 member), "You were removed" and the read-only notice for
  test_9991; still so after restarting the app. test_9991 is now removed from "M4g test" for as long as it exists.
- Vote: long-press test_9999's Nearby message → "Vote to mute" → confirm → "Vote recorded." (5 voters can't be
  reached with two test numbers; the backend tests cover the 5th vote.)

**Next**
- M6 is done. Remaining: M5 replies, M8 history, the Play release (new developer account), rewriting the old
  `AppMainUiTest`.

**Notes**
- Event lines use the phone's time, so with a badly set phone clock they can sit slightly out of order among messages
  (which use server time).
- Lines about someone I blocked are hidden like their messages.

## 2026-12-24 (late night): M6a, personal block
Branch `m6a-personal-block`.

**Done**
- Room v6: `blocked_users` (userId, username, blockedAt); migration 5→6. `MessageDao.latest` leaves out messages from
  blocked users in the query itself, so a chat changes the moment someone is blocked or unblocked, and the 100 shown
  are 100 visible ones.
- `BlockRepository`: block (not myself), unblock, the list; cleared on logout.
- Block from a long-press on someone's message or from the members list (custom channels show names; blocked
  members are marked, with Unblock). A confirmation says they won't be told.
- Channel list: "Log out" moved into a ⋮ menu next to "Blocked users". The Blocked users screen lists them with
  Unblock and explains that the list is kept on this phone only.
- 109 unit tests pass (`BlockRepositoryTest`); debug and release builds, androidTest compile.

**Tested on production (emulator-5554, test_9999 blocking test_9991)**
- Upgrade from v5 kept the messages. Long-press → "Block test_9991" → confirm → their messages vanish from Nearby and
  from "M4g test"; a new message they sent after the block doesn't show. Members list: "test_9991 · blocked" with
  Unblock. Blocked users → Unblock → the list is empty and all their messages, the new one too, are back.

**Next**
- M6b: specify mute, unmute, vote and remove in `api/wire-format.md`, then the backend; M6c the app.

**Notes**
- As decided, blocked users' messages still cause notifications (the server doesn't know about the block yet).
- Gradle's JVM crashed once more (JDK 17.0.6 JIT); its crash log was deleted. The release APK from that run was
  stale, so check its time before installing.

---

## 2026-12-24 (night): blocking decided (open-questions 12–15, 19, 23)
Branch `docs-blocking-decisions`, docs only.

**Done**
- #12: two kinds of blocking: a personal block (app-only at first) and the spec's moderation mute; plus removal
  of a member by a custom channel's creator (new, #23).
- #13: one vote per voter per target, voters in the same zone, a fixed 5 votes within 10 minutes.
- #14: the muted user is told (push, `MUTED` error, `mutedUntil` in `listChannels`); others in the channel see a line
  in the chat and a mark in the members list; the creator can unmute early.
- #15: default-channel votes and mutes are per zone.
- #19: `joinedAt` and `mutedUntil` stored separately; a mute moves `joinedAt` to the mute's end on purpose (penalty).
- #23: a removed member can't rejoin while the channel exists, is told, keeps their messages read-only; a promoted
  creator can remove too.
- ROADMAP: M6 unblocked and split into M6a (personal block, app), M6b (backend + contract), M6c (app moderation).

**Next**
- M6a (app-only, no backend wait), then M6b and M6c.
- Owner: start the new Play developer account early (the closed test takes weeks).

---

## 2026-12-24 (evening): M4g, notification tap opens its channel
Branch `m4g-open-channel-from-notification`; backend branch `notification-channel-id.main`.

**Done**
- Backend: the notification push (the one Android shows) had no data, so a tap couldn't know the channel. It now
  carries `channelId` and `channelName`, nothing else (`pushnotif.tapData`, with a test). The data push is unchanged.
- App: a tap starts MainActivity (or re-enters it: `singleTop`) with those extras. `SessionViewModel.openChannel` holds
  the request until the user is signed in, then `FollowNotificationTaps` opens the channel over the channel list, so
  Back goes to the list. Not again after a rotation.
- Channel not stored yet (tap right after start, list not loaded): the title comes from `channelName` in the route,
  and the chat shows "Connecting…" instead of "gone" until the zone's list has arrived (`ChannelRepository.listedZone`,
  `channelAccess(…, listLoaded)`).
- `PushNotificationService` saves only pushes with `type: message` (the notification push's data has no type).
- Test tags exposed as resource ids for UI Automator.
- 105 unit tests pass; debug and release builds, androidTest compile.

**Tested on production, two emulators**
- Opening with the tap's extras: app in the background → the channel opens with its messages; app closed with Back
  (process alive) → opens, Back goes to the list (repeated 3×); app force-stopped (cold start) → opens after login.
- Notifications off for a custom channel → no notification arrived for a message there; the default channel (still
  on) → notification "test_9991 / Nearby check" arrived. So the server's per-channel switch works.
- After backend PR #74 deployed: tapping a real notification with the app in the background and the channel list on
  screen opens that channel, for a custom channel ("M4g test") and for Nearby.

**Next**
- M4 is done: next the blocking questions (open-questions #12–15, #19), as agreed.

**Notes**
- Earlier "tap did nothing" on the second phone was my test script typing into a Google sign-in screen after the
  app had closed; not reproduced in the app.

---

## 2026-12-24 (later still): M4f, channel actions
Branch `m4f-channel-actions` (made from `m4e-channel-screens`, as #67 wasn't merged yet).

**Done**
- Channel list: "+" opens "New channel" (name rules checked as typed, same as the server's; server errors such as a
  taken name shown under the field); the new channel opens.
- Channel chat: Join button for channels not joined; ⋮ menu with Members (names for custom channels, a count for the
  default channel), Notifications switch (for the default channel one switch for all areas), Leave (with a note when
  the creator leaves or the last member leaves), Delete (creator only). Leave and Delete ask first.
- `ChannelRepository`: after leaving, the list is fetched again (to learn the new creator); the last member leaving
  marks the channel deleted (the server sends no `channelRemoved` to them); the default-channel switch updates every
  stored default channel.
- **End-to-end on production, two emulators:** `test_9999` created "M4f test" → it appeared on `test_9991` live
  (`channelCreated`); `test_9991` joined and sent a message → `test_9999` got it and saw 2 members live
  (`memberJoined`); members list showed both with the creator; the creator left → `test_9991` became creator
  (Delete appeared, `creatorChanged`); notifications switched off; `test_9991` deleted it → `test_9999`'s open chat
  showed "This channel was deleted." with the message still readable.
- Unit tests: 104, all passing (channel name rules, last member leaving, default-channel switch).

**Next**
- M4g: a notification opens its channel; two-emulator test of notifications per channel (on/off).

**Notes**
- Not checked on devices yet: that a channel with notifications off really gets no FCM push (server side is covered
  by its tests); M4g's notification test will cover it.
- Test helper used: `uiautomator dump` + tap by text (scratchpad script), so taps don't depend on screen coordinates.

---

## 2026-12-24 (late night): M4e, channel list and per-channel chat
Branch `m4e-channel-screens`. Merged today: #66 (M4d).

**Done**
- Channel list is the home screen after login (`ChannelListScreen`, route `channels`): zone name in the top bar
  ("Nearby" for a default zone), the default channel first, then custom channels with member counts, creator and
  joined/removed labels; kept live from Room. "Previous areas" lists earlier zones' channels that still have messages.
- Per-channel chat (route `channel/{channelId}`): back arrow, channel/zone name, member count. Sending only when the
  channel is in the current zone, exists and is joined (`ChannelAccess`); otherwise a notice says why (earlier area,
  deleted, expired, gone, not joined). Rotating keeps an open channel open.
- Fix: coming back from the background now logs in with a fresh location. Before, the login used the old reading
  (it ran before the refresh finished, and Android's "last known location" isn't updated unless an app asks), so
  the zone never changed. `SessionManager` waits up to 5 s for a fresh reading on the first login after `start()`;
  `LocationProvider` asks for a current fix first.
- Checked on production: Delhi → Mumbai on emulator-5554 gave a new zone (1 member) with the Delhi channel under
  "Previous areas", readable and not sendable.
- Unit tests: 101, all passing (new `ChannelAccessTest`, `ChannelListStateTest`, fresh-location test).

**Next**
- M4f: create channel, join / leave, delete, members list, notification switch.

**Notes**
- The emulator ignores `emu geo fix` for the fused location. What works:
  `adb shell appops set com.android.shell android:mock_location allow`, then
  `adb shell cmd location providers add-test-provider gps` (and `network`), `set-test-provider-enabled <p> true`,
  `set-test-provider-location <p> --location <lat>,<lng>`. emulator-5554 is left on such a test location (Delhi).

---

## 2026-12-24 (night): M4d, channels data layer (app)
Branch `m4d-channels-data`. Merged today: #65 (M4a wire format), backend #72 (M4b zones), backend #73 (M4c channels).

**Done**
- `wire-format.md`: what M4c settled (`creatorPromoted` and promotion beyond the limit, no `channelRemoved` to the user
  who caused it, default channel `createdAt` null / `lastMessageAt` in memory only, joining one's own default channel,
  one default-channel notification switch per user).
- v2 classes for every new request, reply and push, and the 9 new error codes (with messages in `strings.xml`).
  `LoginReply` carries `zone`; `"nearby"` is gone.
- `SessionManager` keeps the login reply's `zone`, and sends the same location on every reconnect until the app comes
  back from the background (`loginLocation`), so the zone is stable while the app is open.
- Room v5: `zones` and `channels` tables (migration 4→5 drops the old "nearby" messages); message cap 10,000.
- `ChannelRepository`: `listChannels` on every login; channel pushes update the stored list; create / join / leave /
  delete / members / notifications. Channels that disappear stay stored as removed if they have messages.
- The chat screen uses the current zone's default channel, so chat works again: checked on production with the two
  emulators (release build installed over the v4 database; `test_9991`'s message reached `test_9999`).
- Unit tests: 92 (were 68), all passing; new `ChannelRepositoryTest`, wire-format examples for zones and channels.

**Next**
- M4e: channel list screen, per-channel chat, old zones and removed channels read-only.

**Notes**
- FCM's `channelName` isn't stored yet: notifications already show it (the server builds the title); M4g uses it when
  a notification opens a channel the app hasn't listed.

---

## 2026-12-24 (evening): BB-13 fixed on production
Merged today: #62 (M7 notifications), backend #71 (BB-13).

**Done**
- Backend #71 deployed (CI/CD on merge to main). Checked on production with the two emulators: `test_9999` logged out
  and went to the background → a message from `test_9991` reached it neither as a notification nor as any FCM push;
  after logging in again, the next message showed a notification.

**Next**
- M7 is done apart from opening a channel from a notification (needs M4). M4–M6 wait for open-questions 6–15.

**Notes**
- Logging out clears the saved chat, so the chat starts empty after logging in again (no history until M8).

---

## 2026-12-24 (later): M7 notifications, app side
Branch `m7-notifications`. Merged today: #60 (M3c), #61 (open question #20, `clientMessageId` proposal).

**Done**
- Read the backend's v2 push code: for every message it sends offline users (no open connection) a **data** push
  (always reaches `onMessageReceived`) and a separate **notification** push (shown by Android itself in the
  background).
- **Connection only while the app is on screen** (`ShoutboxApp` + `ProcessLifecycleOwner` → `SessionManager.start/stop`;
  `SessionViewModel` no longer starts/stops it). Before, the connection stayed open in the background, so the server
  thought we were online and sent no push: no notifications at all.
- Manifest: Firebase default notification channel (`default_channel`, now named "Messages", created at app start by
  `notifications/MessageNotifications`) and a monochrome icon (`ic_notification`, Material "campaign").
- `PushNotificationService`: data push → `ChatRepository.saveFromFcm` (now ignored while logged out); the app's own
  notification code removed (a notification push only reaches it while the app is open, when the chat already shows
  the message).
- Logged **BB-13** (backend keeps pushing to a phone after logout). BB-12 marked merged (backend #70).
- 1 new unit test; 68 in total, all passing. Release build on the emulator: Home → connection closed after ~1 s,
  reopen → reconnected; channel "Messages" registered.
- **Two-account test** (second Firebase test number +91 9999999991, username `test_9991`, on a second emulator
  `Pixel_7_Pro_API_35`): with `test_9999` in the background, `test_9991` sent a message → notification
  "test_9991 / Notification test from test_9991" with the megaphone icon; tapping it opened the chat with the
  message already saved (from the data push) and the notification gone. A wrong code showed "That code is wrong".

**Next**
- Backend: fix BB-13.
- M4 once open-questions 6–11 are answered.

**Notes**
- Messages sent while the app was in the background reach the chat only through the FCM data push; if FCM doesn't
  deliver one, it's missing until history (M8).

---

## 2026-12-24: M3c, chat on v2, v1 removed (M3 done)
Branch `m3c-chat-v2`. M3b merged as #59.

**Done**
- `data/ChatRepository` (replaces `ShoutRepository`): `send()` → `sendMessage` to `"nearby"`, saves our message with
  the server's `messageId` / `timestamp`; `message` pushes and FCM data (`messageFromFcmData`) saved to Room; clears
  messages on logout. Started from `ShoutboxApp` so it saves pushes from app start.
- Room v4: `messages` table (primary key `messageId`, insert-or-ignore) replaces `notification_table` and
  `name_table`; migration 3→4 drops the old tables (v1 messages have no ids, so they can't be kept).
- `ChatViewModel` (screen-scoped, replaces `ShoutsViewModel`): draft kept if sending fails, error toasts from
  `V2ErrorMessages`, Shout disabled while connecting/sending. Chat screen: title "Nearby" with "Connecting…", own
  messages marked "(you)" in cyan; distance and nearby-user count removed (v2 has neither).
- `PushNotificationService` reads the v2 FCM data (wire-format.md). Removed `Protocol`, `ProtocolTest`, v1 socket and
  `BuildConfig.WS_URL`, `NameRepository`, `LegacyDataImporter`, name/notification DAOs and entities.
- 8 new unit tests (`ChatRepositoryTest`); shared test fakes in `data/auth/FakeAuth.kt`. 67 tests, all passing.
  Debug and release builds pass.
- **Emulator, release build against production:** installed over the M3b build (DB v3 with v1 messages, logged in as
  `test_9999`): migration ran, old messages gone, still logged in, only `/v2/ws` connects; sent "Hello from M3c over
  v2" → shown once as "test_9999 (you)" with server time (echo deduped); still there after a restart.

**Next**
- M4 zones & channels: blocked on open-questions 6–11 (owner to answer).
- Could be done meanwhile: M7 (notification opens the chat; check FCM payloads from the backend), M8 history spec.

**Notes**
- Not tested on a device: a message from *another* user (needs a second account); covered by `ChatRepositoryTest`.
- On the emulator, adb's Enter key adds a space instead of sending (the text box is multi-line); the keyboard's Send
  key and the Shout button send.
- `local.properties` may still have a commented `shoutbox.debug.wsUrl` line; it is no longer read (only
  `shoutbox.debug.wsV2Url`).

---

## 2026-12-23 (night): M3b, phone + OTP + username screens
Branch `m3b-login-screens`. M3a merged as #58.

**Done**
- `data/auth/PhoneAuth` (`FirebasePhoneAuth`): Firebase `verifyPhoneNumber` as a Flow of CodeSent / SignedIn /
  Failed, `verifyCode`, resend with Firebase's resend token, Firebase errors → invalid number / too many requests /
  wrong code / expired / network. `InputRules`: +91, Indian mobile (10 digits starting 6–9), pasted "+91 …" cleaned,
  username rule.
- `LoginScreen` + `LoginViewModel` (phone → code → "Signing you in…" with Try again), `UsernameScreen` +
  `UsernameViewModel` ("can't be changed later" confirmation), `SessionViewModel` (activity-wide: starts/stops the
  session, network/resume, logout). MainActivity picks the screen from the session state (signed out → login, no
  username → username, else chat) and clears the back stack on every change.
- Chat: "Change My Name" removed, **Log out** button with confirmation. v1 shouts use the v2 username.
- Removed `NameScreen`, `NameViewModel`, `InputDialog`. Added `hilt-navigation-compose` 1.2.0 for `hiltViewModel()`
  (1.3+ needs compileSdk 37).
- `FrameTransport.reconnectNow()` (v2 socket now also retries at once on network-available / resume);
  `FirebaseIdTokens.isSignedIn`.
- 4 new unit tests (`InputRulesTest`), 65 in total, all passing. Debug and release builds pass.
- **Tested end to end on the emulator against production v2** (release build, Firebase test number +91 9999999999):
  code sent → code accepted → `userAuth` → username screen → `setUsername` "test_9999" → chat; app restart goes straight
  to chat (`tokenAuth`); Log out → server closes with "logged out", phone screen, no reconnect; signing in again goes
  straight to chat (account keeps its username).

**Next**
- M3c: chat over v2, remove v1 and the old name storage (see ROADMAP).

**Notes**
- The production v2 database now has a test user for +91 9999999999 with username `test_9999`.
- The v1 socket still connects even on the login screen (ShoutsViewModel is created by MainActivity's network
  callback); goes away with v1 in M3c.
- On logout the socket logs "Reconnecting in 1000ms" because the server closes first; the session's disconnect
  cancels it a moment later (checked: no reconnect).
- `NameRepository` / `LegacyDataImporter` are now unused; removed in M3c with a Room migration for `name_table`.

---

## 2026-12-23 (later): M3a, v2 login session (data side)
Branch `m3a-v2-session`. Also merged today: #56 (BB-12), #57 (open question #19).

**Done**
- M3 split into three PRs: **M3a** login session (this one), **M3b** phone + OTP + username screens, **M3c** chat on
  v2 and v1 removed.
- `data/auth/SessionManager`: opens the v2 connection only while the app is started and someone is signed in; on every
  connection sends `tokenAuth`; on `TOKEN_INVALID` gets a Firebase ID token and sends `userAuth` on the same connection;
  signs out only if that fails too. Retries network/`INTERNAL` trouble with growing waits (2 s → 60 s). Also
  `completeSignIn()` (first `userAuth` after OTP), `setUsername`, `logout`, and `updateFcmToken` when the FCM token changes.
  `isReady` = the current connection is logged in.
- `DataStoreSessionStore`: access token encrypted with an Android Keystore AES key; userId and username beside it. The
  file is excluded from backups (the key can't be restored on another phone anyway).
- FCM token and location moved out of `ShoutRepository` into `FcmTokenRepository` and `location/LocationRepository`,
  shared by v1 and v2. `PushNotificationService.onNewToken` now passes new tokens on (v1 re-registers with them).
- Added `firebase-auth` (from the existing Firebase BOM) and `datastore-preferences` 1.3.0.
- 19 new unit tests (`SessionManagerTest`); 61 in total, all passing. Debug and release builds pass; the release
  build on the emulator still runs v1 against production (FCM token fetched, `wss://` connected).

**Next**
- M3b: phone number screen (+91, 10 digits) → `verifyPhoneNumber`, OTP screen (resend cooldown, auto-fill), then
  `SessionManager.completeSignIn()`; username screen.
- M3c: chat over v2 (`sendMessage`, `message` push, dedupe by `messageId`), replace the name screen, remove v1.

**Notes**
- The app must call `SessionManager.start()` while it is open (M3c, from MainActivity/ViewModel); without it the
  connection closes again after the first sign-in.
- If the app is killed between OTP and the `userAuth` reply, Firebase is signed in but nothing is saved: M3b's phone
  screen should notice a Firebase user and call `completeSignIn()` without a new SMS.

---

## 2026-12-23: Backend v2 live, M2 v2 client
PRs: app #51, #52 (M1.5), #53 merged; #54 (BB-10/11 logged), this one (M2). Backend: #67 merged and deployed, #68 open.

**Done**
- **Backend protocol v2 live** at `wss://shoutboxapp.com/v2/ws` (backend #67): envelope, `userAuth` / `tokenAuth` /
  `updateFcmToken` / `logout`, `setUsername`, `sendMessage`, `message` push, interim `"nearby"` channel. No locks in
  v2: `xsync.Map`, atomics and channels (owner requirement, now in the backend's CODING_GUIDELINES.md). Checked from
  outside: error replies for bad Firebase and access tokens; v1 `/ws` still works.
- **BB-11** (v2 could keep a closed connection in the hub after login) fixed in backend #68, not merged yet.
  **BB-10** (v1 Docker DB path missing `?`) logged, open.
- **M2:** `data/remote/v2/` with payload classes for every message, `V2Client` (request/reply matching by
  `requestId`, timeout, connection-lost handling, pushes Flow) and error → string mapping. `ShoutboxSocket` now
  takes its URL; `SocketModule` provides a v1 and a v2 socket. 31 new unit tests (42 in total), all passing. Release
  build on the emulator still connects to v1 production; the v2 socket is never connected yet.

**Next**
- Owner: merge backend #68 and app #54; update Android Studio (2022.3 can't open the project since M1.5).
- M3: phone + OTP screens, `userAuth` / `tokenAuth`, token storage, username screen, switch the app to v2.

**Notes**
- Backend `go.mod` now says go 1.24 (xsync v4 needs it); that made `go test`'s vet stricter, so one v1 line in
  `validator/validator.go` was fixed.
- Backend's v1 tests need the local Docker dev server on :8080 and fail if it is restarting (it live-reloads on
  file changes).

---

## 2026-12-20 – 12-22: Login decided, wire format, wss:// live
PRs: #40 (M1 merged; it also carried #42 FCM token retry and #43 backend bug list), #47, #48, #49, this one.
Backend: shoutbox-backend #65.

**Done**
- **Login decided:** mobile number + OTP via **Firebase Phone Auth**, India only (+91). Owner finished the Firebase
  console setup (Blaze plan, Phone provider, SMS region policy India only, test numbers, debug + release SHA-1/SHA-256,
  Play Integrity API enabled in Cloud project `shoutbox-ba578`).
- **Wire format v2** written in `docs/api/wire-format.md`: envelope with `requestId`, error codes, `userAuth` /
  `tokenAuth` / `updateFcmToken` / `logout`, `setUsername`, `sendMessage`, `message` push.
- **Decided** open-questions 1, 2, 3 (history from backend, later), 4, 5, 17 (unique, permanent usernames), 18.
- **BB-9 fixed:** Caddy TLS proxy in front of the backend (`shoutboxapp.com`, Let's Encrypt, auto-renewed); release
  `WS_URL` is `wss://shoutboxapp.com/ws`. Verified with openssl/curl and the release build on the emulator.
- BB-3 marked fixed (backend #64, which only reached production with #65's deploy because its own deploy failed).

**Next**
- ~~Backend: BB-6~~ done 2026-12-22 (backend #66, key rotated, old key deleted). Next backend: implement wire-format
  v2 (envelope + login + usernames + messages).
- App: M1.5 toolchain upgrade (needed by the Firebase Auth library), then M2 and M3.
- Owner: change the keystore passwords (M1); answer open-questions 6–16 when channels/blocking come up.

**Notes**
- The old Google Play developer account was closed on 2026-06-21 for inactivity; see the Release section in the roadmap.
- Port 8080 is still public for installed apps on `ws://<ip>:8080/ws`; close it once those are gone (BB-9 follow-up).
- Emulator DNS can break on macOS: start it with `-dns-server 8.8.8.8`.
- A release build can't replace a debug-signed install on the emulator; uninstall first.

## 2026-11-28 (session 2): M1 foundation cleanup
Branch `m1-foundation`, 4 commits on top of `main` (docs, build config, dead code, rework). Not merged yet.

**Done**
- All M1 code items (see ROADMAP). Signing values are now in `local.properties` (untracked).
- Verified: debug + minified release builds pass; `ProtocolTest` passes 6/6.
- Tested on the Pixel_XL_API_35 emulator:
  - Upgrade from the old 1.8 release APK, with existing data and offline: the name was imported, old
    messages kept, no crash, backoff 1s/2s/4s.
  - Fresh debug install against a mock v1 server: registration JSON correct, a shout with quotes and a
    backslash round-trips, rotation doesn't reconnect or duplicate, and a server restart gets a reconnect
    plus re-registration.
- The mock server script (Python `websockets`) was kept only in the session scratchpad. Recreate it if
  needed: it answers `type:token` with `{typeofresponse:"token",nearusers}` and broadcasts `type:chat`.

**Next**
- Owner: review/merge `m1-foundation`, change keystore passwords.
- M1.5 toolchain upgrade (recommended), then M2 once open-questions 1–5 are answered.

**Notes**
- `PushNotificationService` saves FCM data messages to Room, and the WebSocket path also saves incoming
  chats. If the server sends both a WS message and an FCM data push for the same shout while the app is
  open, it will appear twice. This was true before M1 too. Revisit in M7 with server-side message IDs.
- Debug builds are now signed with the standard debug key. To switch an emulator/phone from a
  release-signed install to a debug build, uninstall first. Google Sign-In (M3) will need the debug
  SHA-1 registered in Firebase.
- Emulator `adb input keyevent 66` doesn't trigger Compose's IME Send action; tap the Shout button in tests.

## 2026-11-28 (session 1)
**Done**
- Surveyed the existing app (architecture summary is in `CLAUDE.md`).
- Added the backend spec as `docs/api/backend-spec.md`.
- Listed client-side gaps in `docs/api/open-questions.md` (18 items).
- Wrote `docs/ROADMAP.md` (M1–M7).

**Next**
- Start M1 (foundation cleanup). It needs nothing from the backend.
- Backend owner to answer open-questions 1–5 (wire format, push shape, history, auth, `userId` in inputs) so M2 can start.

**Notes**
- The working tree had uncommitted changes from before this session: `versionCode` 9 / `versionName` 1.8, and the WebSocket URL switched to `ws://10.0.2.2:8080/ws` (emulator localhost). Don't ship a release with that URL. M1's BuildConfig task fixes this properly.
