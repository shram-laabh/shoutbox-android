# Backend bugs (found from the Android side)

Bugs in the Go backend (`shram-laabh/shoutbox-backend`) found while testing the app. These are
**backend** fixes; the app should not work around them. Kept separate from `open-questions.md`
(which is about what the contract *should* be).

The backend has its own concurrency backlog in its `CONCURRENCY.md` ("Known concurrency flaws").
Items already listed there are marked **Tracked in backend**; don't duplicate the fix discussion here.

Status values: **Open** · **Suspected** (seen in code, not reproduced) · **Fixed** (add backend commit/PR).

---

## BB-1: First registration never gets a nearby-users list, so the user's shouts are dropped
**Status:** Fixed in backend PR #62 (awaiting merge/deploy) · **Severity:** High (a new user can't chat until they reconnect) · **Found:** 2026-12-05

**Where:** `clientmgmt/manageconn.go` → `respondToTokenMessage`, `addToConnectionRepo`; `HandleMessages`.

**What happens**
1. On `type:token`, the user's DB insert is put on `db_writers_queue` (done later, in the background).
2. `addToConnectionRepo` immediately calls `GetNearbyUsers`, before that insert has run, so the user
   isn't in the DB yet. If no one else is within 5 km, the result is empty and **no `connection_repo`
   entry is created** for this token.
3. On `type:chat`, `HandleMessages` finds no `connection_repo` entry and drops the message.
   Nothing is logged.

The code acknowledges the race in a comment ("totalNearUsers will be inconsistent...").

**Reproduced** (backend at `revive.main`, Pixel 7 Pro API 35 emulator): fresh install, first
registration at 04:15:44 UTC; shouts "bro" and "mhhk" reached the backend (present in
`/tmp/msgs.jsonl`) but were never delivered, and `HandleMessages` logged nothing. After reopening
the app (second registration, user now in DB), a shout was echoed back and
`Total Notification Sent = 0` was logged.

**Fix (PR #62):** always put the registering user into their own list instead of relying on the DB.
Covered by `TestFirstRegistrationReceivesOwnChat` (0 copies before, 1 after) and verified with a
fresh app install against the fixed server.

## BB-2: Re-registering on the same connection duplicates the nearby-users list
**Status:** Fixed in backend PR #62 (awaiting merge/deploy) · **Severity:** Medium · **Found:** 2026-12-05

**Where:** `addToConnectionRepo` does `Get` → `append` → `Set` on every `type:token`.

Reconnecting is fine: `handleDisconnection` deletes the list. But the app also re-sends `type:token`
on the **same** connection whenever its location changes (e.g. GPS drift when the app is resumed).
Each such registration appended the nearby tokens again, so receivers got each shout more than once.
Reproduced by `TestReRegistrationOnSameConnectionDoesNotDuplicateChats`: 2 copies before the fix, 1 after. Related to, but not the same
as, "Slice aliasing from `connection_repo.Get`" in the backend's `CONCURRENCY.md`.

**Fix (PR #62):** rebuild the list on each registration instead of appending.

## BB-3: Users who arrive later don't receive shouts from people already connected
**Status:** Fixed in backend PR #64 (recipients now worked out for each chat; deployed 2026-12-21 together with #65,
because #64's own deploy on 2026-12-10 failed) · **Tracked in backend:** `CONCURRENCY.md` → "Stale nearby peer list (`connection_repo`)"

From the app's point of view: the sender's list is computed only when *they* register, so a
newcomer nearby won't get their shouts until the sender reconnects.

## BB-4: Dropped chats leave no trace in the logs
**Status:** Open · **Severity:** Low (diagnosis only) · **Found:** 2026-12-05

When `HandleMessages` can't find the sender in `connection_repo`, it silently skips the message.
This made BB-1 hard to spot. Log a warning with the sender's token suffix.

## BB-5: Chat accepted before `token`
**Status:** Open · **Tracked in backend:** `CONCURRENCY.md` → "Chat before `token`"

App side: since branch `fix-fcm-token-retry`, the app refuses to send shouts until it has
registered (`SendResult.NOT_REGISTERED`), so it no longer triggers this. Other clients still can.

## BB-6: Firebase service-account key is committed to the backend repo
**Status:** Fixed in backend PR #66 (deployed 2026-12-22). The key now comes from the GitHub secret
`FIREBASE_SERVICE_ACCOUNT_JSON`, is written to the server with owner-only permissions and mounted read-only; it is out of
the repo (`.gitignore`) and the image (`.dockerignore`). The key was **rotated** and the leaked key (`4d60afa1e5…`)
**deleted** in Google Cloud on 2026-12-22, so the copy in git history and old images no longer works.
Same PR: Firebase is loaded once at startup and a missing key no longer exits the server; and a failed push now deletes
the user only when FCM reports the token unregistered (before, any failure deleted every offline recipient). · **Severity:** High (security) · **Found:** 2026-12-05

The Firebase Admin SDK service-account JSON in the backend repo root was committed in `86e03c2`
and is not in `.gitignore`. Anyone with read access to the repo (or its history) can send pushes
and use other Firebase Admin APIs as the project. `Dockerfile.prod` copies the whole repo
(`COPY . .`), so the key is also **inside the `shoutbox-images` image on Docker Hub**; if that
repository is public, the key is public.

**Fix:** in the Firebase / Google Cloud console, create a new key and **revoke the old one**;
load the key from an environment variable or a mounted file outside the repo and image (the path
is hard-coded in `pushnotif/notif_api.go`); add the filename pattern to `.gitignore` and a
`.dockerignore`. Removing it from history is optional once the old key is revoked.

## BB-7: Cleaning up an old connection can wipe out the user's new connection
**Status:** Suspected (seen in code) · **Severity:** Medium · **Found:** 2026-12-07

**Where:** `handleDisconnection` deletes `connection_repo`, `all_connections` and `clients` entries
keyed by the user's **token**, which the old and new connection share.

If the server notices the old connection dropped *after* the app has reconnected and registered again
(common: a dead connection is often detected only after a timeout), the cleanup deletes the **new**
connection's entries. That user then silently stops receiving shouts until they reconnect again.

**Suggested fix:** in `handleDisconnection`, only delete token-keyed entries if they still belong to
the connection being closed (compare the stored `ws` with the closing one).

## BB-8: Re-registering on one connection starts a second writer on the same socket
**Status:** Fixed in backend branch `fix-v1-concurrent-write.main` (with BB-12; not merged yet) · **Severity:** Medium · **Found:** 2026-12-07

**Where:** `addToLiveConnData` creates a new queue and starts `go ws_q.WriteAndPump()` on every
`type:token`, even for a connection that already has one. The old writer goroutine keeps running
(it is never stopped), so two goroutines can write to one socket at once, which gorilla/websocket
does not allow, and the old one leaks. Related to "`WriteAndPump` never stopped" in the backend's
`CONCURRENCY.md`.

**Suggested fix:** create the queue and writer once per connection (on first `token`), and on
re-registration only update the location.

## BB-9: WebSocket connection is unencrypted (`ws://`)
**Status:** Fixed in backend PR #65 (Caddy TLS proxy for `shoutboxapp.com`, deployed 2026-12-21; Let's Encrypt
certificate, auto-renewed). App side: release `WS_URL` → `wss://shoutboxapp.com/ws` (app PR #49). Follow-up: close the
public port 8080 once no installed app uses `ws://<ip>:8080/ws` any more. · **Severity:** High (security, blocks login/M3) · **Found:** 2026-12-21

**Where:** the production server is reached at `ws://103.160.145.251:8080/ws` (plain WebSocket, bare IP, no TLS).

Everything sent over the connection can be read and changed by anyone on the network path (shared
Wi-Fi, ISP). Today that is chat text, location and FCM tokens. Once phone + OTP login lands
(open-questions #4), it will also carry the Firebase ID token and the backend access token: a copied
access token lets someone act as that user.

**Fix:** serve the WebSocket over TLS (`wss://`). That needs a domain name pointing at the server and a
certificate (e.g. Let's Encrypt), either in the Go server or in a reverse proxy in front of it (Caddy or
nginx). Then the app switches its release `WS_URL` to the `wss://` address. Must be done before login ships.

## BB-10: v1 database settings are ignored in Docker (missing `?` in the path)
**Status:** Open · **Severity:** Low (v1 only) · **Found:** 2026-12-23

**Where:** `notificationdb/sqliteapi.go`, Docker path:
`/app/data/mydatabase.db_journal_mode=WAL&_synchronous=NORMAL`. The `?` before the settings is missing (the
local path `./mydatabase.db?_journal_mode=...` has it). So in production SQLite opens a file **named**
`mydatabase.db_journal_mode=WAL&_synchronous=NORMAL`, and WAL mode and `synchronous=NORMAL` are never applied.
v1 works, just with SQLite's defaults (slower writes, readers can be blocked by a writer).

**Fix:** add the `?`. Careful: that changes the file name, so v1 would start with an empty database (users and FCM
tokens gone). Rename the existing file on the server to `mydatabase.db` in the same deploy, or leave v1 as it is
until it is retired in favour of v2 (v2's path in `wsv2/store.go` is correct).

## BB-11: v2 could keep a closed connection in the hub after login
**Status:** Fixed in backend PR #68 (merged and deployed 2026-12-23) · **Severity:** Medium (rare race) · **Found:** 2026-12-23

**Where:** `wsv2/handlers.go` `loggedIn` sets the session, then calls `hub.add`. If the connection closed in
between (failed write, full send queue), `close()` found nothing in the hub to remove, and `add` then stored the
dead connection. The user looked online, so messages to them were dropped and no FCM push was sent, until their
next login.

**Fix:** `hub.add` removes the connection again if it is already closed. Test:
`TestAddAfterCloseLeavesNoDeadConnection`.

## BB-12: v1 server crashes when a chat and a token reply are written at once
**Status:** Fixed in backend PR #70 (merged 2026-12-23) · **Severity:** High (server stops;
also failed 2 of the last 6 deploys) · **Found:** 2026-12-23

**Symptom:** CI's v1 tests fail with "connection refused" from `TestLateArrivalReceivesEarlierUsersChat` on, because
the v1 server process has exited. Same in the 2026-12-10 deploy of backend #64 and the 2026-12-23 deploy of #69 (both
passed on a re-run).

**Cause:** `respondToTokenMessage` wrote the token reply straight to the socket, while the connection's `WriteAndPump`
goroutine could be writing a chat at the same moment. gorilla/websocket panics on two concurrent writes
("concurrent write to websocket connection"); in the pump goroutine nothing recovers that panic, so the whole server
exits. Reproduced locally with a stress client (users registering while others shout): crash on the first try.

**Fix:** every write goes through the connection's queue and its single writer; one writer per connection, reused on a
repeated `token` (also fixes BB-8). Found and fixed while there: `HandleMessages` blocked forever on a full queue (one
stuck receiver stopped delivery for everyone), and on `msg_store` when there was no backup file (`CI=true`: delivery
stopped after 256 chats). After the fix: no crash under stress, 0 data races (was 5 per v1 test run).

## BB-13: v2 keeps sending pushes to a phone after logout
**Status:** Fixed in backend PR #71 (merged and deployed 2026-12-24; checked on production with two emulators) ·
**Severity:** Medium (privacy: a logged-out phone keeps showing other
people's messages) · **Found:** 2026-12-24

**Where:** `wsv2/handlers.go` `logout` only calls `store.RevokeAccessToken`. The user's `FCMToken` stays in the
database and in `userDirectory`, so `channelUsers` keeps counting the logged-out user as "offline with a token" and
`deliver` keeps pushing to that phone.

**Effect:** after Log out, the phone still gets FCM pushes for nearby messages. The app ignores the data push when
nobody is logged in, but the **notification** push is shown by Android itself (app in the background), with the
sender's name and the text. The app can't prevent that. Same after a ban/revoke, and when the phone's next user logs in
with a different account, two accounts share the token (each message is pushed twice).

**Fix (suggested):** on `logout`, clear that user's FCM token (database and `userDirectory`) along with the access
token. `userAuth`/`tokenAuth`/`updateFcmToken` set it again on the next login. Test: after `logout`, a nearby
`sendMessage` pushes nothing to that user.

**Fix (backend PR #71, branch `fix-logout-push.main`):** `logout` clears the user's FCM token in the database and the
`UserDirectory`. Whenever an account sets a token (`userAuth`, `tokenAuth`, `updateFcmToken`), every *other* account
loses that token, so a phone gets pushes only for the account logged in on it now (shared with the dead-token cleanup).
Test `TestNoPushesAfterLogoutOrAccountSwitch` (logout; two accounts on one phone, via login and via `updateFcmToken`)
failed before the fix and passes after; `go test -race -count=5 ./wsv2/` passes. The app needs no change: it sends its
token again at every login.
