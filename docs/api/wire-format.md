# Wire format (protocol v2)

How the app and the backend talk over the WebSocket. Decided 2026-12-21 (open-questions #1, #4, #5).
Covers the envelope, errors, login, usernames and messages (open-questions #2, #17, #18 decided 2026-12-22), and zones
and channels (open-questions #6–#11 decided 2026-12-24; M4), moderation (M6) and history and replies (open-questions
#3, M8 and M5). New operations get added here as their open questions are answered; they all use the same envelope.

## Transport
- **WebSocket only.** No HTTP/REST endpoints.
- **Endpoint: `wss://shoutboxapp.com/v2/ws`** (backend package `wsv2`). Protocol v1 stays on `/ws` for installed
  apps; the two don't share users or messages.
- Encrypted (`wss://`, backend-bugs BB-9, fixed). Debug builds: `ws://10.0.2.2:8080/v2/ws` against a local backend.
- One JSON object per WebSocket text frame.
- Field names are camelCase. Receivers **ignore unknown fields**, so either side can add fields without breaking the other.
- Times are Unix epoch **milliseconds** (number). Coordinates are numbers (`lat`, `lng`).
- IDs (`userId`, `channelId`, `messageId`, …) are JSON **strings**, even if numeric in the database.

## Envelope
Three kinds of message.

**Request** (app → server):
```json
{"type": "sendMessage", "requestId": "r42", "payload": { ... }}
```
- `requestId`: string chosen by the app, unique on that connection. The server never interprets it, only echoes it.

**Reply** (server → app), exactly one per request: either success or error.
```json
{"type": "sendMessage.ok", "requestId": "r42", "payload": { ... }}
```
```json
{"type": "error", "requestId": "r42", "code": "MUTED", "message": "You are muted for 12 more minutes"}
```
- Success type is the request type + `.ok`. `payload` may be `{}`.
- `code` is from the fixed list below; the app decides what to show from `code`. `message` is for logs and debugging.
- Some errors carry a `details` object with facts the app needs (only where a code says so), e.g. `MUTED`:
  `{"type": "error", "requestId": "r42", "code": "MUTED", "message": "…", "details": {"mutedUntil": 1769001800000}}`,
  or `RATE_LIMITED`: `"details": {"retryAfter": 800}`.
- An error not tied to a request (e.g. malformed JSON) has `"requestId": null`.

**Push** (server → app, not a reply): no `requestId`.
```json
{"type": "message", "payload": { ... }}
```

## Who is the user
- After a successful `userAuth` or `tokenAuth`, the server stores the `userId` **on the connection** and binds
  `UserWSDirectory[userId] = conn`. Every later request on that connection acts as that user.
- Requests **never** carry `userId` or `accessToken` (except the two auth requests). The server keeps its data keyed by
  `userId` as designed, but takes the `userId` from the connection's verified login, never from a message.
- Before login, only `userAuth` and `tokenAuth` are accepted; anything else gets `NOT_AUTHENTICATED`.
- The server closes a connection that hasn't logged in within 30 seconds.
- **One connection per user:** logging in on a new connection closes the user's older one.

## Login operations

### `userAuth`: first login (or after the access token stopped working)
The app has just signed in with Firebase Phone Auth and has a Firebase ID token.
```json
{"type": "userAuth", "requestId": "r1", "payload": {
  "firebaseIdToken": "eyJhbGciOi...",
  "lat": 28.6139, "lng": 77.2090,
  "fcmToken": "dXyz..."
}}
```
Server: verifies `firebaseIdToken` with the Firebase Admin SDK, reads the verified phone number, finds the user with
that number or creates one (own `userId`), issues an access token, stores it (memory + Postgres), binds the connection.
```json
{"type": "userAuth.ok", "requestId": "r1", "payload": {
  "accessToken": "opaque-random-string",
  "accessTokenExpiresAt": 1769000000000,
  "userId": "1234",
  "username": null,
  "zone": {"zoneId": "872a1072bffffff", "kind": "default", "zoneName": null}
}}
```
- `zone`: the user's zone for this connection, worked out from `lat`/`lng` (see [Zones](#zones)).
- `username` is `null` for a new user, who must then choose one with [`setUsername`](#setusername).
- Errors: `FIREBASE_TOKEN_INVALID` (bad, expired or wrong-project Firebase token), `BAD_REQUEST`.

### `tokenAuth`: every later connection
First message on every new connection when the app has an access token.
```json
{"type": "tokenAuth", "requestId": "r1", "payload": {
  "accessToken": "opaque-random-string",
  "lat": 28.6139, "lng": 77.2090,
  "fcmToken": "dXyz..."
}}
```
```json
{"type": "tokenAuth.ok", "requestId": "r1", "payload": {
  "accessTokenExpiresAt": 1769000000000,
  "userId": "1234",
  "username": "chaiwala42",
  "zone": {"zoneId": "d7", "kind": "defined", "zoneName": "IIT Delhi Main Building"}
}}
```
- Error `TOKEN_INVALID` (unknown, expired or revoked token): the server **keeps the connection open, not logged in**.
  The app gets a fresh Firebase ID token (no SMS needed while Firebase still has the user signed in) and sends
  `userAuth` on the same connection. Only if that fails does the app show the phone number screen.

### `updateFcmToken`
FCM tokens change from time to time. Sent whenever Firebase gives the app a new one.
```json
{"type": "updateFcmToken", "requestId": "r7", "payload": {"fcmToken": "dNew..."}}
```
Reply: `updateFcmToken.ok` with `{}`.

### `logout`
```json
{"type": "logout", "requestId": "r9", "payload": {}}
```
Server revokes this connection's access token, replies `logout.ok` with `{}`, then closes the connection. The app also
deletes its stored token and signs out of Firebase.

### `deleteAccount`
Deletes the user's account for good (Google Play requires it; open-questions #24). The app asks "Delete your account?"
first.
```json
{"type": "deleteAccount", "requestId": "r10", "payload": {}}
```
Server, in this order:
1. Takes the user out of every custom channel, as [`leaveChannel`](#leavechannel) does: the other members get
   `memberLeft` with `"reason": "left"`, a creator is replaced, a channel whose last member leaves is deleted.
2. Deletes the user's messages from the [history](#history). Replies to them keep their `replyOf`, but lose their
   `replyTo` quote (`null` from then on).
3. Deletes the account: phone number, username (free for others from then on), location, FCM token, access tokens,
   mutes, removals and votes. Also deletes the user from Firebase Authentication.
4. Replies `deleteAccount.ok` with `{}`, then closes the connection.

[Reports](#reports) filed by or about the user are kept (90 days) for abuse handling. Messages already delivered stay
on the other phones. The phone number can sign up again later, as a new account. The app then clears its data and
signs out of Firebase, as after `logout`. Errors: only `INTERNAL`.

Without the app, a user can ask for deletion at `https://shoutboxapp.com/delete-account`. The operator confirms it's
their number and deletes it the same way (backend admin command).

### Login rules
- **Access token:** opaque random string (not a JWT), looked up on each `tokenAuth`. Valid **30 days**; every
  successful `tokenAuth` moves the expiry to now + 30 days. Revoking it (logout, ban) also closes that user's open
  connection via `UserWSDirectory`.
- A token is only checked when a connection logs in; an open connection stays logged in until it closes.
- **Recycled phone numbers:** whoever proves the number with Firebase gets the existing account for that number
  (same as WhatsApp). No special handling.
- Users are keyed by the backend's own `userId`; the phone number and Firebase UID are stored as attributes.
- `userAuth` / `tokenAuth` on a connection that is already logged in → `ALREADY_AUTHENTICATED` (avoids re-binding
  problems like backend-bugs BB-8).

## Usernames

### `setUsername`
Sent once, after the first login, when the login reply had `"username": null`.
```json
{"type": "setUsername", "requestId": "r3", "payload": {"username": "chaiwala42"}}
```
```json
{"type": "setUsername.ok", "requestId": "r3", "payload": {"username": "chaiwala42"}}
```
- Rules: 4–20 characters, letters `A–Z a–z`, digits and `_`. Stored as typed; **uniqueness ignores case**.
- **Permanent:** there is no rename operation. A second `setUsername` gets `USERNAME_ALREADY_SET`.
- Errors: `USERNAME_TAKEN`, `USERNAME_INVALID`, `USERNAME_ALREADY_SET`.
- Until a username is set, `sendMessage` gets `USERNAME_REQUIRED`.

## Zones
Decided in open-questions #6 and #7.
- **The app only knows coordinates.** The server works out the zone; the app never computes H3 indexes.
- **Default zones:** every H3 resolution-7 cell (~2.8 km across) is a zone. `zoneId` is the H3 index as a hex string
  (`"872a1072bffffff"`), `kind` is `"default"`, `zoneName` is `null` (the app shows "Nearby"; place names:
  open-questions #22).
- **Defined zones:** places such as a college building or a concert ground, defined on the server as a set of finer H3
  cells (resolution 8 and up) in any shape. `zoneId` is `"d"` + a number (`"d7"`), `kind` is `"defined"`, `zoneName`
  is the place's name. Each cell belongs to exactly one zone (defined zones never overlap); a defined zone takes its
  area out of the resolution-7 zone around it. The operator makes and changes them in the zone editor
  (open-questions #29), while the server runs: a login after a change gets the new zones. A retired defined zone
  covers no area any more, but its `zoneId` stays valid, so its channels stay readable like any previous zone's.
- **Lookup:** the defined zones, from the finest resolution down to 8; otherwise the resolution-7 cell.
- **Border rule:** at login, if the user's previous zone is within ~100 m of the new position, they stay in it, unless
  the new position is inside a defined zone (entering a defined zone is immediate).
- **One zone per connection.** The zone is set at `userAuth` / `tokenAuth` and doesn't change while the connection is
  open. The app sends the same location on every reconnect while it stays on screen, and a fresh one when it comes
  back from the background. There is no `updateLocation`.
- **Changing zone** (a login lands in a different zone than the user's last one): the server removes the user from the
  old zone's custom channels (with creator promotion, see [`leaveChannel`](#leavechannel)), and their pushes stop.
  The app keeps the old zones' messages on the phone, readable but not sendable.

## Channels
Decided in open-questions #8–#11.
- **Default channel:** one per zone, `channelId` = `zoneId` + `".0"` (`"872a1072bffffff.0"`). Everyone whose zone it
  is belongs to it, automatically; it can't be left or deleted.
- **Custom channels:** created by users, at most **256** per zone. `channelId` is `"c"` + a number (`"c1043"`) and is
  **never reused**, so messages stored on a phone under an old channel's id never mix with a new channel. (The spec's
  `hexGroup.1..256` numbering stays inside the server, as the 256 limit.)
- **Creator:** each custom channel has one. A user can be creator of at most **2** channels at once, however they
  became creator (created or promoted).
- **Expiry:** a custom channel with no message for **4 hours** (counted from its last message, or from its creation if
  it has none) is removed: [`channelRemoved`](#channelremoved-push) with `"reason": "expired"`.
- **Membership** is kept on the server: closing the app or losing the connection never removes anyone from a channel.
- A username is required before `createChannel` or `joinChannel` (`USERNAME_REQUIRED`).
- **Channel names:** 3–30 characters after trimming spaces at the ends; English letters `A–Z a–z`, digits, spaces and
  `- _ & ' .`; unique within a zone, ignoring case. Stored as typed.

### Channel object
Used in replies and pushes.
```json
{
  "channelId": "c1043",
  "kind": "custom",
  "name": "Cricket tonight",
  "memberCount": 12,
  "joined": true,
  "isCreator": false,
  "creatorUsername": "chaiwala42",
  "creatorPromoted": false,
  "notifications": true,
  "createdAt": 1769000000000,
  "lastMessageAt": 1769000500000,
  "mutedUntil": null,
  "removedFromChannel": false
}
```
- `kind`: `"default"` or `"custom"`. For the default channel: `name` is `null` (the app shows the zone's name or
  "Nearby"), `creatorUsername` is `null`, `isCreator` and `creatorPromoted` are `false`, `joined` is `true`,
  `createdAt` is `null`, and `lastMessageAt` is only known since the server last started (else `null`).
- `creatorPromoted`: `true` when the current creator took over after the previous one left, rather than created the
  channel (the app can show "took over" instead of "created by").
- `joined`, `isCreator` and `notifications` are about the user who receives it.
- `notifications`: whether this user gets FCM notifications for it (see
  [`setChannelNotifications`](#setchannelnotifications)); `false` when not joined.
- `createdAt` (custom channels) and `lastMessageAt` are epoch milliseconds.
- `lastMessageAt` is `null` if the channel has no messages.
- `mutedUntil`: when this user's [mute](#moderation) in this channel ends (epoch ms), or `null` if not muted. For the
  default channel it is the mute in that zone's default channel.
- `removedFromChannel`: `true` if the creator [removed](#removemember) this user; then `joined` is `false` and
  `joinChannel` fails with `REMOVED_FROM_CHANNEL` for as long as the channel exists. Always `false` for the default
  channel.

### `listChannels`
Sent as soon as the app is open and logged in, to fill the channel list.
```json
{"type": "listChannels", "requestId": "r4", "payload": {"lat": 28.6139, "lng": 77.2090}}
```
- `lat` / `lng`: the location the app logged in with on this connection.
```json
{"type": "listChannels.ok", "requestId": "r4", "payload": {
  "zone": {"zoneId": "872a1072bffffff", "kind": "default", "zoneName": null},
  "channels": [ {channel object: the default channel}, {channel object}, ... ]
}}
```
- The default channel comes first, then the custom channels, newest first.
- Errors: `OUT_OF_ZONE` (the coordinates are in another zone than this connection's), `BAD_REQUEST`.
- Afterwards the list stays current through [`channelCreated`](#channelcreated-push) and
  [`channelRemoved`](#channelremoved-push).

### `createChannel`
```json
{"type": "createChannel", "requestId": "r5", "payload": {"name": "Cricket tonight"}}
```
```json
{"type": "createChannel.ok", "requestId": "r5", "payload": {"channel": {channel object}}}
```
- Created in the user's zone; the creator is its first member, with notifications on.
- Everyone else in the zone gets [`channelCreated`](#channelcreated-push).
- Errors: `CHANNEL_NAME_INVALID`, `CHANNEL_NAME_TAKEN`, `CHANNEL_LIMIT_REACHED` (already creator of 2), `ZONE_FULL`
  (256 custom channels), `USERNAME_REQUIRED`.

### `joinChannel`
```json
{"type": "joinChannel", "requestId": "r6", "payload": {"channelId": "c1043"}}
```
```json
{"type": "joinChannel.ok", "requestId": "r6", "payload": {"channel": {channel object}}}
```
- Joining a channel the user is already in succeeds and changes nothing; so does joining the default channel of the
  user's own zone (the reply carries the default channel). Notifications start on.
- The channel's other members with the app open get [`memberJoined`](#memberjoined--memberleft-push).
- Errors: `CHANNEL_NOT_FOUND` (unknown, expired or deleted), `OUT_OF_ZONE` (a channel of another zone),
  `USERNAME_REQUIRED`, `REMOVED_FROM_CHANNEL` (the creator removed this user).

### `leaveChannel`
```json
{"type": "leaveChannel", "requestId": "r7", "payload": {"channelId": "c1043"}}
```
Reply: `leaveChannel.ok` with `{}`.
- The other members with the app open get [`memberLeft`](#memberjoined--memberleft-push).
- **If the creator leaves** (also when they change zone), the member who joined earliest after them becomes creator,
  skipping members who are already creator of 2 channels; if every remaining member is, the earliest-joined one
  becomes creator anyway (beyond the limit). The new creator gets [`creatorChanged`](#creatorchanged-push), and the
  channel's `creatorPromoted` becomes `true`.
- If the last member leaves, the channel is deleted ([`channelRemoved`](#channelremoved-push), `"reason": "deleted"`).
- Errors: `NOT_IN_CHANNEL`, `CANNOT_LEAVE_DEFAULT`, `CHANNEL_NOT_FOUND`.

### `deleteChannel`
Creator only.
```json
{"type": "deleteChannel", "requestId": "r8", "payload": {"channelId": "c1043"}}
```
Reply: `deleteChannel.ok` with `{}`. Everyone else in the zone with the app open gets
[`channelRemoved`](#channelremoved-push) with `"reason": "deleted"`.
- Errors: `NOT_CREATOR`, `CANNOT_DELETE_DEFAULT`, `CHANNEL_NOT_FOUND`.

### `channelMembers`
Sent when the app opens a channel or its member list.
```json
{"type": "channelMembers", "requestId": "r9", "payload": {"channelId": "c1043"}}
```
```json
{"type": "channelMembers.ok", "requestId": "r9", "payload": {
  "channelId": "c1043",
  "memberCount": 12,
  "members": [
    {"userId": "1234", "username": "chaiwala42", "isCreator": true, "joinedAt": 1769000000000, "mutedUntil": null},
    {"userId": "88", "username": "asha_k", "isCreator": false, "joinedAt": 1769000100000, "mutedUntil": 1769001900000}
  ]
}}
```
- Members in the order they joined. A mute moves the member's `joinedAt` to the mute's end
  ([penalty](#moderation)), so they move down the list.
- `mutedUntil`: when that member's mute ends, or `null`.
- **Default channel:** `members` is `null`: only the count is shared (a list of names would show strangers who is near
  them; open-questions #8).
- Errors: `NOT_IN_CHANNEL` (custom channels: members only), `CHANNEL_NOT_FOUND`.

### `setChannelNotifications`
The user's choice in settings, per channel. Stored on the server, so it sends no FCM notifications for a channel that
is off. For the **default channel** it is one choice per user, the same in every zone (turning "Nearby" off keeps it
off after moving).
```json
{"type": "setChannelNotifications", "requestId": "r10", "payload": {"channelId": "c1043", "enabled": false}}
```
Reply: `setChannelNotifications.ok` with `{}`.
- Errors: `NOT_IN_CHANNEL`, `CHANNEL_NOT_FOUND`.

### Channel pushes
Sent only over the WebSocket, to users whose app is open; never as FCM notifications. The user whose request caused
one doesn't get it: their reply already says what happened.

#### `channelCreated` (push)
To everyone in the zone except the creator.
```json
{"type": "channelCreated", "payload": {"channel": {channel object}}}
```

#### `channelRemoved` (push)
To everyone in the zone (except the user who deleted it or left last). The app removes it from the list; if the user was a member, its messages stay readable on the
phone with "This channel was deleted" / "This channel expired", and sending is disabled.
```json
{"type": "channelRemoved", "payload": {"channelId": "c1043", "reason": "deleted"}}
```
- `reason`: `"deleted"` (by its creator, or the last member left) or `"expired"` (4 hours without messages).

#### `creatorChanged` (push)
To the new creator only, when the previous creator left.
```json
{"type": "creatorChanged", "payload": {"channelId": "c1043"}}
```

#### `memberJoined` / `memberLeft` (push)
To the channel's other members, custom channels only.
```json
{"type": "memberJoined", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k", "memberCount": 13}}
```
```json
{"type": "memberLeft", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k", "memberCount": 12,
  "reason": "left"}}
```
- "Left" means leaving the channel (`leaveChannel`, changing zone), never closing the app.
- `reason` (`memberLeft` only): `"left"`, or `"removed"` when the creator [removed](#removemember) them (the app can
  show "asha_k was removed").

## Moderation
Decided in open-questions #13–15, #19, #23. (A **personal block** is app-only and isn't part of the protocol.)

- **Mute:** a muted user can read a channel but not send to it (`sendMessage` → `MUTED`) for **30 minutes**.
  - Custom channel: the creator mutes ([`muteMember`](#mutemember)) and can unmute early
    ([`unmuteMember`](#unmutemember)). A promoted creator has the same rights.
  - Default channel: by vote ([`voteMute`](#votemute)). **5 different voters within 10 minutes** mute the target in
    that zone's default channel only; elsewhere they can talk.
  - Muting again while muted restarts the 30 minutes (votes: a new round of 5 after the mute ends).
  - **Penalty:** a mute also moves the member's `joinedAt` to `mutedUntil`, so they drop in the order used to pick a
    new creator ([`leaveChannel`](#leavechannel)). A muted member who becomes creator stays muted until it ends.
  - A mute ends by itself at `mutedUntil`; no push is sent then (the app counts down itself).
- **Remove** ([`removeMember`](#removemember)): custom channels, creator only. The removed user can't join that
  channel again for as long as it exists.
- Nobody can mute, vote against or remove themselves (`CANNOT_TARGET_SELF`).

### `muteMember`
Custom channels, creator only.
```json
{"type": "muteMember", "requestId": "r20", "payload": {"channelId": "c1043", "userId": "88"}}
```
```json
{"type": "muteMember.ok", "requestId": "r20", "payload": {"mutedUntil": 1769001900000}}
```
- Everyone else in the channel with the app open, the muted user too, gets [`memberMuted`](#membermuted-push).
- Errors: `NOT_CREATOR`, `CUSTOM_CHANNEL_ONLY`, `USER_NOT_IN_CHANNEL` (the target isn't a member), `CANNOT_TARGET_SELF`,
  `NOT_IN_CHANNEL`, `CHANNEL_NOT_FOUND`.

### `unmuteMember`
Custom channels, creator only: ends a mute early.
```json
{"type": "unmuteMember", "requestId": "r21", "payload": {"channelId": "c1043", "userId": "88"}}
```
Reply: `unmuteMember.ok` with `{}`. Unmuting someone who isn't muted succeeds and changes nothing (no push).
- Everyone else in the channel with the app open, the unmuted user too, gets [`memberUnmuted`](#memberunmuted-push).
- The penalty on `joinedAt` stays.
- Errors: as `muteMember`.

### `voteMute`
Default channel of the voter's own zone only.
```json
{"type": "voteMute", "requestId": "r22", "payload": {"channelId": "872a1072bffffff.0", "userId": "88"}}
```
Reply: `voteMute.ok` with `{}`: the app shows "Vote recorded" and never learns the count.
- One vote per voter per target in a 10-minute round: the round starts with its first vote; a repeat vote changes
  nothing. At the 5th voter the target is muted, the round ends, and everyone in the zone with the app open (the
  target and the voters too) gets [`memberMuted`](#membermuted-push) with `"by": "vote"`.
- The target must be in the zone now (connected with this zone). A vote against someone already muted succeeds and
  changes nothing.
- Errors: `DEFAULT_CHANNEL_ONLY`, `OUT_OF_ZONE` (another zone's default channel), `USER_NOT_IN_ZONE` (the target
  isn't in this zone now), `CANNOT_TARGET_SELF`, `USERNAME_REQUIRED`.

### `removeMember`
Custom channels, creator only.
```json
{"type": "removeMember", "requestId": "r23", "payload": {"channelId": "c1043", "userId": "88"}}
```
Reply: `removeMember.ok` with `{}`.
- The removed user gets [`removedFromChannel`](#removedfromchannel-push); the other members get
  [`memberLeft`](#memberjoined--memberleft-push) with `"reason": "removed"`.
- From then on, for that user: the channel has `joined: false` and `removedFromChannel: true`, `joinChannel` fails with
  `REMOVED_FROM_CHANNEL`, no messages or FCM pushes from it. The messages already on their phone stay readable.
- Errors: as `muteMember`.

### Moderation pushes
Over the WebSocket only, to members whose app is open, like the [channel pushes](#channel-pushes). The creator whose
request caused one doesn't get it.

#### `memberMuted` (push)
Custom channel: to its members. Default channel: to everyone in the zone.
```json
{"type": "memberMuted", "payload": {
  "channelId": "c1043", "userId": "88", "username": "asha_k", "mutedUntil": 1769001900000, "by": "creator"
}}
```
- `by`: `"creator"` or `"vote"` (voters stay anonymous). The app shows a line in the chat ("asha_k was muted for 30
  minutes by the creator" / "… by people nearby") and, if `userId` is the user's own, replaces the input with "You're
  muted in this channel until 14:35".

#### `memberUnmuted` (push)
Same recipients as `memberMuted`; only after `unmuteMember`, not when a mute simply ends.
```json
{"type": "memberUnmuted", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k"}}
```

#### `removedFromChannel` (push)
To the removed user only.
```json
{"type": "removedFromChannel", "payload": {"channelId": "c1043"}}
```
- The app shows "You were removed from this channel" and keeps its messages read-only.

## Messages

### `sendMessage`
```json
{"type": "sendMessage", "requestId": "r12", "payload": {
  "channelId": "c12",
  "text": "hi",
  "replyOf": null
}}
```
- `replyOf`: `messageId` of the message being replied to, or `null`. It must be a message the server still
  [keeps](#history) in the **same channel**, else `REPLY_NOT_FOUND` (the app says the message is too old to reply to).
```json
{"type": "sendMessage.ok", "requestId": "r12", "payload": {
  "messageId": "m981",
  "timestamp": 1769000000000,
  "recipients": 3
}}
```
- `messageId` and `timestamp` are assigned by the server; the app shows its own message with them so it sorts
  correctly and can be replied to. `recipients` (spec P1) is optional.
- Text: 1–1000 characters after trimming spaces, else `BAD_REQUEST`.
- Only to a channel of the user's current zone that they are a member of (the default channel always).
- Errors: `NOT_IN_CHANNEL` (not a member, or a custom channel of an old zone), `OUT_OF_ZONE` (the default channel of
  another zone), `CHANNEL_NOT_FOUND`, `USERNAME_REQUIRED`, `MUTED` (with `details.mutedUntil`; see [Moderation](#moderation)),
  `REPLY_NOT_FOUND`, `RATE_LIMITED` (see below).
- **Send limit** (open-questions #27): each user can send a burst of **5** messages, then **1 a second** (a token
  bucket: 5 tokens, one comes back every second), counted over all channels together and kept across reconnects.
  A send beyond it gets `RATE_LIMITED` with `details.retryAfter`: milliseconds until the next send would be
  accepted. Nothing is stored or delivered; the app keeps the text so the user can send it again.

### `message` (push)
Sent to every member of the channel whose app is open, **including the sender**; the app matches the sender's copy to its own message
by `messageId` and doesn't show it twice. The sender's `sendMessage.ok` is always sent before that copy.
```json
{"type": "message", "payload": {
  "messageId": "m981",
  "channelId": "c12",
  "senderId": "1234",
  "senderUsername": "chaiwala42",
  "text": "hi",
  "replyOf": null,
  "replyTo": null,
  "timestamp": 1769000000000
}}
```
A reply:
```json
{"type": "message", "payload": {
  "messageId": "m990",
  "channelId": "c12",
  "senderId": "88",
  "senderUsername": "asha_k",
  "text": "count me in",
  "replyOf": "m981",
  "replyTo": {"messageId": "m981", "senderId": "1234", "senderUsername": "chaiwala42", "text": "hi"},
  "timestamp": 1769000060000
}}
```
- `timestamp` is server time; the app sorts by it, never by the phone's clock.
- `replyTo`: the message being replied to, as the server had it when the reply was sent, or `null` when this isn't a
  reply. `text` is its first 100 characters, with "…" added if it was longer. The server copies it into the reply, so
  the quote stays even after the original is no longer [kept](#history), and the app can show it without having the
  original. `replyOf` is always `replyTo.messageId` (kept for older apps).
- No `distance` (zones replace the old distance radius).
- **FCM notification** to members who aren't connected and have [notifications](#setchannelnotifications) on for
  that channel, **grouped** (open-questions #28): one notification per channel, which the next one replaces
  (Android `tag` and collapse key = `channelId`), and at most one every **2 minutes** per user and channel.
  - The first message after a quiet spell is notified at once: title = `senderUsername · channelName` (just the
    sender's username for the default channel), body = text.
  - Later ones within the 2 minutes are held; when they're up, one notification for all of them replaces the
    earlier one: title = the channel's name ("Nearby" for the default channel), body =
    `"<n> new messages · <senderUsername>: <text>"` (the newest). `notification_count` = n.
  - n counts the channel's messages since the user was last connected; it starts again when they log in. A held
    notification is dropped if they come back (or log out) first.
- Its data carries `channelId` and `channelName` only (`channelName` empty for the default channel). Android hands
  them to the app when the notification is tapped, and the app opens that channel.
- There is **no data push** with the message itself any more (until 2026-12-25 there was one, `type: "message"`;
  the app still saves one if it comes). The app loads what it missed with [`channelHistory`](#history) when the
  channel opens.

### History
The server keeps every channel's messages for **24 hours, at most the newest 200 per channel** (open-questions #3),
and deletes older ones. A deleted or expired custom channel's messages are deleted with it. They are stored, so a
server restart or deploy doesn't lose them.

#### `channelHistory`
The app asks when it opens a channel or joins one, and after reconnecting while a channel is open, for the messages
newer than the newest one it has:
```json
{"type": "channelHistory", "requestId": "r30", "payload": {"channelId": "c12", "after": "m981"}}
```
- `after`: the `messageId` of the newest message the app has in that channel, or `null` for everything kept. If the
  server no longer keeps that message (or never had it), the reply holds everything kept.
```json
{"type": "channelHistory.ok", "requestId": "r30", "payload": {
  "channelId": "c12",
  "messages": [
    {"messageId": "m990", "channelId": "c12", "senderId": "88", "senderUsername": "asha_k", "text": "count me in",
     "replyOf": "m981",
     "replyTo": {"messageId": "m981", "senderId": "1234", "senderUsername": "chaiwala42", "text": "hi"},
     "timestamp": 1769000060000}
  ]
}}
```
- `messages`: the same objects as the [`message` push](#message-push), **oldest first**, at most 200 (everything fits in
  one reply, so there is no paging). The app stores them like pushed ones, dropping duplicates by `messageId`.
- Allowed where the user could send: the default channel of their zone, or a custom channel of their zone they are a
  member of (also while [muted](#moderation)). A new member gets the channel's kept messages from before they joined.
- Messages of users the app blocked are included; the app hides them, as it does pushed ones.
- Errors: `NOT_IN_CHANNEL` (not a member, removed, or a custom channel of an old zone), `OUT_OF_ZONE` (the default
  channel of another zone), `CHANNEL_NOT_FOUND`.

## Reports
Google Play requires a way to report offensive messages and users (open-questions #25). Reports go to the operator,
who reviews them with a backend admin command; users never see them.

### `report`
```json
{"type": "report", "requestId": "r40", "payload": {
  "userId": "88", "messageId": "m990", "reason": "harassment", "details": "keeps insulting people"}}
```
- `userId`: who is reported. `messageId`: the message reported, or `null` to report the user.
- `reason`: one of `spam`, `harassment`, `hate`, `sexual`, `violence`, `other`.
- `details`: optional free text, at most 500 characters (`null` or omitted for none).
- Reply: `report.ok` with `{}`.
- The server stores the reporter, the reported user's id and username, and, if it still keeps the message, its
  channel, text and time (so the operator sees what was said, not what the reporter claims). A message the server no
  longer keeps is reported without its text. Reporting the same message or user again replaces the earlier report.
- At most **20 reports per user per 24 hours**. Reports are deleted after 90 days.
- The app offers to block the reported user afterwards (blocking stays app-only, open-questions #12).
- Errors: `USER_NOT_FOUND` (unknown `userId`), `CANNOT_TARGET_SELF`, `REPORT_LIMIT_REACHED`, `BAD_REQUEST` (unknown
  reason, details too long).

## Web pages
Served by the backend over HTTPS, outside the protocol: `https://shoutboxapp.com/privacy` (privacy policy),
`/terms` (terms of use: no harassment, hate, sexual content, threats, spam or illegal content; the operator may
remove content and accounts) and `/delete-account` (explains in-app deletion; a form to ask for deletion without the
app). The app links to the first two from the login screen and its menu.

## Error codes
| Code | When |
|---|---|
| `BAD_REQUEST` | Malformed JSON, unknown `type`, missing or wrong-typed field |
| `NOT_AUTHENTICATED` | Any request other than `userAuth` / `tokenAuth` before login |
| `ALREADY_AUTHENTICATED` | `userAuth` / `tokenAuth` on a connection that is already logged in |
| `FIREBASE_TOKEN_INVALID` | `userAuth` with a Firebase ID token that fails verification |
| `TOKEN_INVALID` | `tokenAuth` with an unknown, expired or revoked access token |
| `USERNAME_REQUIRED` | `sendMessage`, `createChannel` or `joinChannel` before a username is set |
| `USERNAME_TAKEN` | `setUsername` with a name someone else has (ignoring case) |
| `USERNAME_INVALID` | `setUsername` with a name that breaks the rules |
| `USERNAME_ALREADY_SET` | `setUsername` when the user already has one |
| `NOT_IN_CHANNEL` | `sendMessage`, `channelHistory`, `leaveChannel`, `channelMembers` or `setChannelNotifications` on a channel the user isn't a member of |
| `OUT_OF_ZONE` | A channel or coordinates of another zone than this connection's |
| `CHANNEL_NOT_FOUND` | Unknown, expired or deleted `channelId` |
| `CHANNEL_NAME_INVALID` | `createChannel` with a name that breaks the rules |
| `CHANNEL_NAME_TAKEN` | `createChannel` with a name already used in the zone (ignoring case) |
| `CHANNEL_LIMIT_REACHED` | `createChannel` when the user is already creator of 2 channels |
| `ZONE_FULL` | `createChannel` when the zone has 256 custom channels |
| `NOT_CREATOR` | `deleteChannel`, `muteMember`, `unmuteMember` or `removeMember` by someone other than the creator |
| `CANNOT_LEAVE_DEFAULT` | `leaveChannel` on the default channel |
| `CANNOT_DELETE_DEFAULT` | `deleteChannel` on the default channel |
| `MUTED` | `sendMessage` while muted in that channel; `details.mutedUntil` says until when |
| `CUSTOM_CHANNEL_ONLY` | `muteMember`, `unmuteMember` or `removeMember` on a default channel |
| `DEFAULT_CHANNEL_ONLY` | `voteMute` on a custom channel |
| `USER_NOT_IN_CHANNEL` | `muteMember`, `unmuteMember` or `removeMember` on someone who isn't a member |
| `USER_NOT_IN_ZONE` | `voteMute` against someone who isn't in the zone now |
| `CANNOT_TARGET_SELF` | Muting, voting against, removing or reporting yourself |
| `REMOVED_FROM_CHANNEL` | `joinChannel` on a channel whose creator removed this user |
| `USER_NOT_FOUND` | `report` with an unknown `userId` |
| `REPORT_LIMIT_REACHED` | `report` when the user already sent 20 reports in the last 24 hours |
| `REPLY_NOT_FOUND` | `sendMessage` with a `replyOf` the server doesn't keep in that channel (too old, another channel, unknown) |
| `RATE_LIMITED` | `sendMessage` faster than the send limit (5 at once, then 1 a second); `details.retryAfter` says in how many milliseconds to try again |
| `INTERNAL` | Server-side failure; the app may retry |

Feature codes are added with their features.
