# Open Questions: Backend Spec → Android Client

Gaps in [backend-spec.md](backend-spec.md) that block or shape client work.
When one is answered, record the decision here and update the spec or roadmap.

Status key: **OPEN** · **DECIDED** (decision noted inline)

## Blocking: needed before M2 (API client)

1. **OPEN: Wire format.** The spec names operations but not their JSON. Need for every request, response and server push:
   - an envelope (e.g. `{"type": "send_message", "requestId": "...", "payload": {...}}`)
   - field names and types
   - how a response is matched to its request (a `requestId`?)
   - error shape (e.g. `{"type": "error", "code": "OUT_OF_ZONE", "message": "..."}`) and the list of error codes

   Everything goes over the WebSocket (spec §5). Confirm there is no HTTP/REST endpoint at all.
2. **OPEN: Incoming message push.** The spec covers `sendMessage` input but not what *other* clients receive. Proposed fields: `messageID`, `channelID`, `hexGroupID`, `senderId`, `senderUsername`, `data`, `replyOf`, `timestamp` (server time). Distance is no longer computed; confirm it's dropped.
3. **OPEN: Message history.** Messages go to S3 only. When a user opens the app or joins a channel, do they get any backlog? If not, the client only shows messages received while connected (plus its local cache). Replies to a message the client never saw can't show their parent. Should the push include a parent snippet?
4. **OPEN: Auth details.**
   - **DECIDED (2026-12-20): login is by mobile number + OTP**, not Google/email sign-in. The spec's `googleID` input
     must change.
   - **DECIDED (2026-12-20): Firebase Phone Auth** sends and checks the OTP (not a backend SMS provider). The app signs
     in with Firebase, gets a Firebase ID token, and sends it in `userAuth` in place of `googleID`. The backend verifies
     it with the Firebase Admin SDK and reads the verified phone number from it. Chosen because it is far less to build,
     comes with abuse protection and SMS auto-fill, and Firebase is already used for FCM.
   - **Proposed:** the backend keys users by its own `userId` and stores the phone number (and Firebase UID) as
     attributes, so moving to a different OTP provider later doesn't change user identity.
   - **DECIDED (2026-12-20): India only.** Firebase SMS region policy allows only India (+91); the app's phone screen
     is fixed to +91 (no country picker).
   - Still open:
     - What happens when a phone number changes owner (a new person signs in with an old user's number)?
     - Owner setup: enable Phone sign-in and the Blaze (paid) plan in Firebase, register the debug and release SHA-1/SHA-256
       fingerprints, enable Play Integrity, and add test phone numbers for emulators.
   - What does the client send when it already has an `accessToken`? Is it the first WS message?
   - Does the token expire? `Refresh_token` is stored but there's no refresh API.
   - What happens when the token is invalid? Close code, or an error message?
   - Spec says `userAuth` returns `ACK` but also that the access token is "sent back to frontend". Confirm the auth response carries `accessToken`, `userId`, `username`, `zoneId`/`hexGroupID`, zone `name`.
5. **OPEN: Remove `userId` from `sendMessage` / `create channel` inputs.** The server should derive it from the access token; otherwise a client could post as someone else.

## Needed before M3 (Channels)

6. **OPEN (TBD 1): Location.** Location is only sent at auth. When the user moves to another zone:
   - is there an `updateLocation` call?
   - is the client told its new `hexGroupID`?
   - what happens to its joined custom channels in the old zone?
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

## Lower priority

16. **OPEN: Push notifications (FCM).** Which events trigger a push: every message in joined channels, only the default channel, only replies to me? What is the data payload shape?
17. **OPEN: Usernames.** Chosen by the user at first login (there is no Google profile name now that login is phone + OTP)? Can they be changed? Must they be unique?
18. **OPEN: `sendMessage` ACK.** It will carry the recipient count (P1). Will it also return the server-assigned `messageID` and timestamp? The client needs these to show its own message and allow replies to it.
