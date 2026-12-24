# Wire format (protocol v2)

How the app and the backend talk over the WebSocket. Decided 2026-12-21 (open-questions #1, #4, #5).
Covers the envelope, errors, login, usernames and messages (open-questions #2, #17, #18 decided 2026-12-22), and zones
and channels (open-questions #6–#11 decided 2026-12-24; M4). History and blocking operations get added here as their
open questions are answered; they all use the same envelope.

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
  area out of the resolution-7 zone around it.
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
  "lastMessageAt": 1769000500000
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
  `USERNAME_REQUIRED`.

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
    {"userId": "1234", "username": "chaiwala42", "isCreator": true, "joinedAt": 1769000000000},
    {"userId": "88", "username": "asha_k", "isCreator": false, "joinedAt": 1769000100000}
  ]
}}
```
- Members in the order they joined.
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
{"type": "memberLeft", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k", "memberCount": 12}}
```
- "Left" means leaving the channel (`leaveChannel`, changing zone), never closing the app.

## Messages

### `sendMessage`
```json
{"type": "sendMessage", "requestId": "r12", "payload": {
  "channelId": "c12",
  "text": "hi",
  "replyOf": null
}}
```
- `replyOf`: `messageId` of the message being replied to, or `null`.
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
  another zone), `CHANNEL_NOT_FOUND`, `USERNAME_REQUIRED`; mute/block errors are defined with open-questions #14.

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
  "timestamp": 1769000000000
}}
```
- `timestamp` is server time; the app sorts by it, never by the phone's clock.
- No `distance` (zones replace the old distance radius).
- **FCM push** to members who aren't connected and have [notifications](#setchannelnotifications) on for that
  channel: a data message with the same fields as strings (`type: "message"`, `messageId`, `channelId`,
  `channelName`, `senderId`, `senderUsername`, `text`, `timestamp`, and `replyOf` only when set), plus a separate
  notification (title = `senderUsername · channelName`, or just the sender's username for the default channel;
  body = text). `channelName` is empty for the default channel. The app drops duplicates by `messageId`.
- The separate notification push carries `channelId` and `channelName` in its data (nothing else). Android hands
  them to the app when the notification is tapped, and the app opens that channel.

### History (later priority)
Planned, not built yet (open-questions #3): the server keeps the last 24 hours, up to 200 messages per channel, and the
app asks for messages newer than its newest one when it opens or joins a channel. The operation will be specified here
when it is scheduled.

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
| `NOT_IN_CHANNEL` | `sendMessage`, `leaveChannel`, `channelMembers` or `setChannelNotifications` on a channel the user isn't a member of |
| `OUT_OF_ZONE` | A channel or coordinates of another zone than this connection's |
| `CHANNEL_NOT_FOUND` | Unknown, expired or deleted `channelId` |
| `CHANNEL_NAME_INVALID` | `createChannel` with a name that breaks the rules |
| `CHANNEL_NAME_TAKEN` | `createChannel` with a name already used in the zone (ignoring case) |
| `CHANNEL_LIMIT_REACHED` | `createChannel` when the user is already creator of 2 channels |
| `ZONE_FULL` | `createChannel` when the zone has 256 custom channels |
| `NOT_CREATOR` | `deleteChannel` by someone other than the creator |
| `CANNOT_LEAVE_DEFAULT` | `leaveChannel` on the default channel |
| `CANNOT_DELETE_DEFAULT` | `deleteChannel` on the default channel |
| `INTERNAL` | Server-side failure; the app may retry |

Feature codes are added with their features (example: `MUTED`, with blocking).
