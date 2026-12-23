# Wire format (protocol v2)

How the app and the backend talk over the WebSocket. Decided 2026-12-21 (open-questions #1, #4, #5).
Covers the envelope, errors, login, usernames and messages (open-questions #2, #17, #18 decided 2026-12-22). Channel,
history and blocking operations get added here as their open questions are answered; they all use the same envelope.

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
  "zoneId": "8a2a1072b59ffff",
  "zoneName": "Connaught Place"
}}
```
- **Until zones exist (M4), `zoneId` and `zoneName` are `null`.**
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
  "zoneId": "8a2a1072b59ffff",
  "zoneName": "Connaught Place"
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

## Messages

### Channels until M4: `"nearby"`
Zones and channels aren't built yet (open-questions 6–11). Until then there is **one channel, `"nearby"`**: a
message reaches every v2 user within **5 km** of the sender's location at their last `userAuth` / `tokenAuth`, like
protocol v1. Any other `channelId` gets `NOT_IN_CHANNEL`. Real channels replace this in M4.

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
- Errors: `NOT_IN_CHANNEL`, `USERNAME_REQUIRED`; mute/block errors are defined with open-questions #14.

### `message` (push)
Sent to every member of the channel, **including the sender**; the app matches the sender's copy to its own message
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
- **FCM push** to users who aren't connected: a data message with the same fields as strings (`type: "message"`,
  `messageId`, `channelId`, `senderId`, `senderUsername`, `text`, `timestamp`, and `replyOf` only when set), plus a
  separate notification (title = sender's username, body = text). The app drops duplicates by `messageId`.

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
| `USERNAME_REQUIRED` | `sendMessage` before a username is set |
| `USERNAME_TAKEN` | `setUsername` with a name someone else has (ignoring case) |
| `USERNAME_INVALID` | `setUsername` with a name that breaks the rules |
| `USERNAME_ALREADY_SET` | `setUsername` when the user already has one |
| `NOT_IN_CHANNEL` | `sendMessage` to a channel the user isn't a member of |
| `INTERNAL` | Server-side failure; the app may retry |

Feature codes are added with their features (examples: `OUT_OF_ZONE`, `NOT_CREATOR`, `CHANNEL_LIMIT`, `MUTED`).
