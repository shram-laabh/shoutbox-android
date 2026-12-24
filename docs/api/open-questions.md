# Open Questions: Backend Spec → Android Client

Gaps in [backend-spec.md](backend-spec.md) that block or shape client work.
When one is answered, record the decision here and update the spec or roadmap.

Status key: **OPEN** · **DECIDED** (decision noted inline)

## Blocking: needed before M2 (API client)

1. **DECIDED (2026-12-21): Wire format.** Envelope format: requests carry `type` + `requestId` + `payload`; the
   server echoes `requestId` in exactly one reply (`<type>.ok` or `error` with a fixed `code`); pushes have no
   `requestId`. WebSocket only, no HTTP endpoints. Full details: [wire-format.md](wire-format.md). Chosen over flat
   messages so the app can tell exactly which request succeeded or failed.
2. **DECIDED (2026-12-22): Incoming message push.** `{"type":"message","payload":{messageId, channelId, senderId,
   senderUsername, text, replyOf, timestamp}}` with server time. `distance` is dropped (zones replace the radius).
   `messageId` also lets the app drop the duplicate when the same message arrives over WebSocket and FCM.
   Details: [wire-format.md](wire-format.md#messages).
3. **DECIDED (2026-12-22): Message history comes from the backend, later.** The server keeps the last **24 hours, up
   to 200 messages per channel** and deletes older ones; the app asks for messages since its newest one when it opens
   or joins a channel. **Later priority:** until then the app shows only messages received while connected or by FCM
   push (as today). Rejected: having the oldest channel member's phone supply history (often offline, can be faked,
   inconsistent between phones, and it would pass through the server anyway). Still open, decide with M5: should a
   reply push carry a short parent snippet for parents the app never received?
4. **DECIDED: Auth details.** Full details: [wire-format.md](wire-format.md#login-operations).
   - **(2026-12-20) Mobile number + OTP**, not Google/email sign-in, via **Firebase Phone Auth**: the app sends the
     Firebase ID token in `userAuth`; the backend verifies it with the Firebase Admin SDK and reads the phone number.
     Chosen because it is far less to build, comes with abuse protection and SMS auto-fill, and Firebase is already
     used for FCM. **India only** (+91; Firebase SMS region policy set). Firebase console setup done.
   - **(2026-12-21) Reconnect:** first message on every connection is `tokenAuth` with the access token, location and
     FCM token.
   - **(2026-12-21) Login reply** carries `accessToken`, `accessTokenExpiresAt`, `userId`, `username` (`null` for a new
     user), `zoneId`, `zoneName`.
   - **(2026-12-21) Token lifetime:** opaque access token, valid 30 days, renewed to now + 30 days on every successful
     `tokenAuth`. No refresh token: the server looks the token up on every login and can revoke instantly, and Firebase
     already provides the silent re-login path. The stored `Refresh_token` in the spec is not needed.
   - **(2026-12-21) Invalid token:** error `TOKEN_INVALID`, connection stays open (not logged in) so the app can send
     `userAuth` with a fresh Firebase token on the same connection.
   - **(2026-12-21) Recycled numbers:** whoever proves the number gets the existing account. No special handling.
   - **(2026-12-21)** Users are keyed by the backend's own `userId`; phone number and Firebase UID are attributes.
   - Added: `logout` (revokes the token, closes the connection) and `updateFcmToken` operations.
5. **DECIDED (2026-12-21): No `userId` or `accessToken` in requests.** The server keys its data by `userId` as designed,
   but takes the `userId` from the connection's verified login (stored on the connection at `userAuth`/`tokenAuth`),
   never from a message, so a client can't act as someone else.

## Needed before M3 (Channels)

6. **DECIDED (2026-12-24): Location and moving to another zone.** (Also settles the spec's TBD 1: no coordinates in
   `createChannel`, `sendMessage` or `joinChannel`.)
   - **No background location.** The app can't read the location while it's closed without the "Allow all the time"
     permission, which Google Play rarely accepts for a chat app. So the server knows the location from the last time
     the app was opened, and notifications keep coming from that zone until the app is opened somewhere else.
   - **No `updateLocation` call. The zone is fixed while the app is open.** The location is sent only at login
     (`userAuth`/`tokenAuth`). The app reads it when it comes to the screen and sends that same location on every
     reconnect until it goes to the background, so walking across a border or a network drop doesn't change the zone.
   - **The login reply carries the user's current zone** (and, with M4, its default channel and channel list).
   - **Moving to a new zone** (seen at the next login): the server removes the user from the old zone's custom
     channels, so their notifications stop. If the user created one of them, the next-oldest member becomes its
     creator (as when a creator leaves). The app shows "You're in a new area", and the old zones' channels stay
     **readable but not sendable**: sending only in the current zone.
   - **Old messages stay on the phone** with no time limit, under one overall cap on stored messages (all zones and
     channels together): past the cap the oldest are deleted. The cap is 1,000 today; proposed 10,000 for M4 (at
     most ~10 MB).
   - **Border drift:** the server keeps the user in their previous zone if the new position is within ~100 m of it,
     so GPS drift at a border doesn't flip zones (and drop custom channels) at every login.
7. **OPEN: `list channel(token, H3ID)` input.** Should the client compute H3 indexes? That means bundling the H3 library with native code. Simpler for the client: send lat/lng, or let the server use the user's known zone. Should the default channel (`hexGroup.0`) be included in the list?
8. **OPEN: Server-initiated channel events.** Does the server push events for:
   - channel expired (4h inactivity)?
   - channel deleted by its creator?
   - you were promoted to creator?
   - member joined or left (for member counts)?

   Without these the client must poll `list channel`.
9. **OPEN: Joined channels on reconnect.** After a reconnect or app restart, does the server return the user's current joined channels (from `channel_vector`), or must the client re-join?
10. **OPEN: Default channel.** Is every user automatically in their zone's default channel?
11. **OPEN: Create-channel limits.** What is the error when the creator already has 2 channels, or when the zone has no free IDs (256 max)? Are there limits on channel name length or characters?

## Needed before M4 (Blocking)

12. **OPEN: What "blocking" means.** The spec describes **moderation**: a 30-min mute in a channel, by the creator or by vote in the default channel. Do we *also* want a **personal block** ("hide this user's messages from me")? That could be client-only with no backend work.
13. **OPEN: Vote dedup.** In the default channel, can one user vote several times against the same target within 10 minutes? The spec has no voter set. Is the threshold `> 5` (6 votes) or `>= 5`?
14. **OPEN: Blocked-user feedback.** Is a blocked user told they're muted, and until when (so the client can disable input and show a countdown)? What error does `sendMessage` return when muted?
15. **OPEN: Spec detail.** Is the vote counter per channel or global? `default_channel_block` lives on the User, so a user's votes from one zone would carry into another.
19. **OPEN: `channel_vector` holds two different times in one field.** Per channel it stores both the user's **join
    time** (used to pick the "second-oldest member" as the new creator when the creator leaves) and their **mute
    expiry** (blocking sets it to now + 30 min; `sendMessage` is rejected while it is in the future). A mute
    overwrites the join time, so after the mute ends the user looks as if they joined 30 minutes after being muted
    and drops in the promotion order. Suggested fix: store two values per channel, `joinedAt` and `mutedUntil`.

## Lower priority

16. **OPEN: Push notifications (FCM).** Which events trigger a push: every message in joined channels, only the default channel, only replies to me? What is the data payload shape?
17. **DECIDED (2026-12-22): Usernames are unique and permanent.** Chosen once, after the first login
    (`username` is `null` in the login reply until then); cannot be changed. Uniqueness ignores case ("Chaiwala" and
    "chaiwala" clash). 4–20 characters: letters, digits, `_`. The app warns "This can't be changed later" before
    saving. Taken → `USERNAME_TAKEN`. A recycled phone number keeps its account, so also its username.
    Details: [wire-format.md](wire-format.md#setusername).
18. **DECIDED (2026-12-22): `sendMessage` reply** carries the server-assigned `messageId` and `timestamp`, so the
    sender's own message can be shown in order and replied to; the recipient count (spec P1) is an optional extra field.
20. **OPEN (proposal, 2026-12-24): `clientMessageId` so a retried send isn't stored twice.** Today, if
    `sendMessage` times out or the connection drops before `sendMessage.ok`, the app can't tell whether the server
    stored the message. If the user sends it again, the server stores it twice with two `messageId`s, and everyone
    nearby sees it twice.
    - **Proposal:** `sendMessage` gets an optional `clientMessageId`: a random string (e.g. a UUID) the app makes per
      message and reuses for every retry of that message.
      ```json
      {"type": "sendMessage", "requestId": "r12", "payload": {
        "channelId": "nearby", "text": "hi", "replyOf": null, "clientMessageId": "3f1c9a2e-…"
      }}
      ```
    - **Server:** if the same user already sent a message with that `clientMessageId` (remembered for e.g. 24 hours),
      reply `sendMessage.ok` with the **original** `messageId` and `timestamp` and don't store or broadcast it again.
      Without the field, behave as today. The `message` push could carry `clientMessageId` back to the sender only, so
      the app can match it to its "sending…" message even if the reply was lost.
    - **App (once agreed):** show the message at once as "sending…", retry automatically on Timeout/ConnectionLost
      with the same `clientMessageId`, replace it with the server's `messageId`/`timestamp` when the reply arrives.
    - To decide: accept as proposed? How long does the server remember ids? Push the field to the sender only, or
      not at all?
