# Backend bugs (found from the Android side)

Bugs in the Go backend (`shram-laabh/shoutbox-backend`) found while testing the app. These are
**backend** fixes; the app should not work around them. Kept separate from `open-questions.md`
(which is about what the contract *should* be).

The backend has its own concurrency backlog in its `CONCURRENCY.md` ("Known concurrency flaws").
Items already listed there are marked **Tracked in backend**; don't duplicate the fix discussion here.

Status values: **Open** · **Suspected** (seen in code, not reproduced) · **Fixed** (add backend commit/PR).

---

## BB-1: First registration never gets a nearby-users list, so the user's shouts are dropped
**Status:** Open · **Severity:** High (a new user can't chat until they reconnect) · **Found:** 2026-12-05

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

**Suggested fix:** write the user's location synchronously before `GetNearbyUsers`, or always put
the registering user into their own list instead of relying on the DB.

## BB-2: Re-registering adds to the nearby-users list instead of replacing it (duplicates)
**Status:** Suspected · **Severity:** Medium · **Found:** 2026-12-05

**Where:** `addToConnectionRepo` does `Get` → `append` → `Set` on every `type:token`.

The app re-registers after every reconnect (by design: rotation-safe, but network drops happen).
Each registration appends the nearby tokens again without clearing the old list, so the same
receiver can appear several times and get each shout more than once. Related to, but not the same
as, "Slice aliasing from `connection_repo.Get`" in the backend's `CONCURRENCY.md`.

**To confirm:** register, reconnect twice, send one shout; count how many copies arrive.

**Suggested fix:** rebuild the list on each registration (`Set` a fresh slice) rather than appending.

## BB-3: Users who arrive later don't receive shouts from people already connected
**Status:** Open · **Tracked in backend:** `CONCURRENCY.md` → "Stale nearby peer list (`connection_repo`)"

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
**Status:** Open · **Severity:** High (security) · **Found:** 2026-12-05

The Firebase Admin SDK service-account JSON in the backend repo root was committed in `86e03c2`
and is not in `.gitignore`. Anyone with read access to the repo (or its history) can send pushes
and use other Firebase Admin APIs as the project.

**Fix:** in the Firebase / Google Cloud console, create a new key and **revoke the old one**;
load the key from an environment variable or a mounted file outside the repo; add the filename
pattern to `.gitignore`. Removing it from history is optional once the old key is revoked.
