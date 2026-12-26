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
   inconsistent between phones, and it would pass through the server anyway).
   **DECIDED (2026-12-24): reply quotes come from the server.** Every reply carries `replyTo` (the original's id,
   sender and first 100 characters), which the server copies from the message it keeps, so a quote can't be faked
   and shows even when the phone never received the original. So M8 (the server keeping messages) comes before M5.
   Rejected: quoting only what's on the phone (often missing), and the sender's app sending the quote (could
   misquote). History is `channelHistory` in [wire-format.md](wire-format.md#history).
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
     channels together): past the cap the oldest are deleted. The cap is 1,000 today; **10,000** from M4 (accepted; at
     most ~10 MB).
   - **Border drift:** the server keeps the user in their previous zone if the new position is within ~100 m of it,
     so GPS drift at a border doesn't flip zones (and drop custom channels) at every login.
7. **DECIDED (2026-12-24): Zones, and what `listChannels` sends.**
   - **The app knows only coordinates.** `listChannels` sends `lat`/`lng`: the location the app logged in with
     (#6: the zone is fixed while the app is open). The server works out the zone; the app never computes H3.
   - **A zone is one or more H3 cells.** By default every **H3 resolution 7** cell (~2.8 km across, 5.2 km²) is a
     zone of its own. The server can also keep **defined zones** for meaningful places (a college building, a concert
     ground), made of finer cells (resolution 8–11+) in any shape. Each cell belongs to exactly one zone, so defined
     zones never overlap (the server rejects an overlap); a defined zone takes its area out of the resolution-7 zone
     around it. Lookup: check the defined zones from the finest resolution down to 8, else the resolution-7 cell.
     Who defines zones and with what tool: the operator, in a map editor on the server (#29, 2026-12-26).
     Note: today's "nearby" is a 5 km circle (~78 km²), so a default zone is ~15× smaller.
   - **When:** the app asks for the list as soon as it's opened. Channels created later in that zone reach the app
     as a server push, so the list on the phone stays current (part of #8).
   - **Border rule (#6) and defined zones:** entering a defined zone is immediate; the ~100 m "stay in the previous
     zone" rule applies only when leaving a zone.
   - **The default channel is listed first.**
   - **Zone in replies:** `zoneId`, `kind` (`default` or `defined`) and `zoneName` (defined zones only). The app shows
     "Nearby" for default zones. Place names for default zones: #22.
8. **DECIDED (2026-12-24): Channel events and member lists.** Events go over the existing WebSocket, as pushes (no
   `requestId`), only to users whose app is open; none of them is sent as an FCM notification. No REST for this: a
   request on the open, logged-in connection costs less than a REST call, and REST can't announce anything (REST may
   come later for large downloads such as history or images).
   - **Channel created** → pushed to everyone in the zone, so the channel list stays current (#7).
   - **Channel expired** (4 h without messages) → pushed to everyone in the zone; the app removes it from the list.
   - **Channel deleted by its creator** → pushed to everyone in the zone; its members also see "This channel was
     deleted".
   - **You became the creator** (the previous creator left) → pushed to the new creator only.
   - **Members, custom channels:** `channelMembers(channelId)` request returns the full list with usernames (the app
     asks when a channel or its member list is opened); `memberJoined` / `memberLeft` pushes with the username go to
     that channel's members whose app is open, so a list on screen stays current. "Left" means leaving the channel
     (Leave, moving zone (#6), removed), not closing the app. No "online now" status (privacy).
   - **Members, default channel:** a count only ("38 people nearby"), no names: everyone in the zone is in it, so a
     name list would show strangers who is near them, and could be very long.
   - **Channel list** carries member counts, refreshed at each app open.
9. **DECIDED (2026-12-24): Joined channels survive reconnects.** Membership is kept on the server; closing the app or
   losing the connection never removes anyone from a channel (only the reasons in #8 do). No re-joining: the channel
   list the app asks for at each open (#7) marks each channel `joined: true/false`. If the zone changed at that login,
   the old zone's custom channels are already gone (#6).
   - Not covered here: messages sent while the connection was dead but the server hadn't noticed yet (e.g. in a lift)
     are lost: neither delivered nor pushed. Once the server notices, it sends FCM instead, and the app saves those
     even while open. Fix with history (M8) and `clientMessageId` (#20).
10. **DECIDED (2026-12-24): Everyone is in their zone's default channel.** Joined automatically at login in a zone;
    it can't be left.
    - **Notifications per channel, chosen by the user in settings** (default channel and each custom channel), on by
      default. The choice is stored **on the server**, so it doesn't send those pushes at all (instead of the phone
      receiving and hiding them). Which other events cause a notification: #16.
11. **DECIDED (2026-12-24): Create-channel limits and names.**
    - **Limits:** creator of at most **2** channels at once, however they became creator (created or promoted); at
      most **256** channels per zone.
    - **Errors:** `CHANNEL_LIMIT_REACHED` ("You can run up to 2 channels at a time"), `ZONE_FULL` ("This area already
      has the maximum number of channels"), `CHANNEL_NAME_INVALID`, `CHANNEL_NAME_TAKEN`.
    - **Names:** 3–30 characters after trimming spaces at the ends; English letters `A–Z a–z`, digits, spaces and
      `- _ & ' .`; no emoji or line breaks. Unique within a zone, ignoring case. Other scripts (Hindi, Tamil…): later.
    - **Promotion when a creator leaves:** skips members who already run 2 channels and goes to the next-oldest; if
      nobody is left, the channel is deleted.
    - Bad-word filtering of names: part of moderation (#12–15).

## Needed before M4 (Blocking)

12. **DECIDED (2026-12-24): Blocking is two separate things.**
    - **Personal block** ("I don't want to see this person"): from a message (long-press) or the members list. The
      app hides their messages from me in every channel and zone until I unblock them (Settings → Blocked users).
      They aren't told. **App-only at first:** the list is kept on the phone, no backend work; it is lost on logout or
      reinstall, and their messages still cause notifications. Storing it on the server (survives a new phone,
      server stops pushing their messages to me) can come later.
    - **Moderation mute** (spec): 30 minutes without sending in one channel; by the creator in a custom channel, by
      vote in the default channel. Details: #13–15, #19.
    - **Removal** (new, not in the spec): a custom channel's creator can also remove a member from the channel.
      Details: #23.
13. **DECIDED (2026-12-24): Default-channel vote.** One vote per voter per target: the server keeps the set of
    voters for the current 10-minute window, and a repeat vote changes nothing. Only users in the same zone at that
    moment can vote, not against themselves and only against someone in that zone. A fixed **5 votes** (`>= 5`)
    within 10 minutes mutes for 30 minutes; a small zone with fewer than 5 people can't mute anyone, accepted.
    The voter only sees "Vote recorded", never the count.
14. **DECIDED (2026-12-24): What a mute looks like.**
    - The muted user gets a push (`muted`: `channelId`, `mutedUntil`, and whether the creator or a vote did it;
      voters stay anonymous). The app replaces the input with "You're muted in this channel until 14:35" and turns
      it back on by itself; reading still works.
    - `sendMessage` while muted → error `MUTED` with `mutedUntil` (covers a missed push).
    - `listChannels` carries `mutedUntil` per channel (null if not muted), so a reconnect shows it at once.
    - **Others in the channel are told:** a line in the chat ("asha was muted for 30 minutes by the creator" /
      "… by people nearby"), and a "muted" mark in the members list until it ends. An early unmute is announced too.
    - The creator can unmute early (members list). Muting again during a mute restarts the 30 minutes.
15. **DECIDED (2026-12-24): Default-channel votes and mutes are per zone.** Votes count toward one zone's default
    channel and the mute applies only there (voters must be in that zone, #13). In another zone the user can talk.
    Custom-channel mutes are per channel.
19. **OPEN: `channel_vector` holds two different times in one field.** Per channel it stores both the user's **join
    time** (used to pick the "second-oldest member" as the new creator when the creator leaves) and their **mute
    expiry** (blocking sets it to now + 30 min; `sendMessage` is rejected while it is in the future). A mute
    overwrites the join time, so after the mute ends the user looks as if they joined 30 minutes after being muted
    and drops in the promotion order. Suggested fix: store two values per channel, `joinedAt` and `mutedUntil`.
    **DECIDED (2026-12-24):** two separate values, `joinedAt` and `mutedUntil`, **and** a mute deliberately moves
    `joinedAt` to `mutedUntil`, as a penalty: after a mute the user ranks as if they joined then, so they drop in the
    creator promotion order. A muted member who becomes creator (e.g. the only one left) stays muted until it ends.

21. **OPEN (from #7, 2026-12-24): Indoor GPS and small defined zones.** Inside buildings the phone's position can be
    off by 30–100 m, so a building drawn tightly at resolution 11 (~57 m cells) would miss people standing in it.
    Suggestion: define zones with a margin of one ring of cells around the place. To decide when zones get defined.
22. **OPEN (from #7, 2026-12-24): Place names for default zones** (show "Connaught Place" instead of "Nearby").
    The server would look up a name once per resolution-7 cell (reverse geocoding) and remember it. Notes so far:
    - Only cells where users actually are need a name: likely a few thousand, each looked up once.
    - **Google Geocoding API:** 10,000 free requests a month, then paid per 1,000. At that volume, about free. To
      check before choosing: the current rate, and Google's terms on storing results (they limit keeping Google
      content, which matters for a name kept per cell) and on showing it without a Google map.
    - **OpenStreetMap Nominatim (public server):** free, but at most 1 request/s and it discourages app traffic;
      fine for a one-off lookup per cell from the server, with a cache. OSM data may be stored, with attribution
      ("© OpenStreetMap contributors"). Paid OSM-based providers (LocationIQ, OpenCage, Stadia Maps…) or our own
      Nominatim if it grows.
    - The name of a ~2.8 km hexagon is a guess (the nearest locality); it can be wrong near borders.

23. **DECIDED (2026-12-24): Removing a member from a custom channel.** Only the creator (a promoted creator too, same
    rights) can remove a member. A removed user can't join that channel again for as long as it exists (channels
    expire after 4 h). They are told ("You were removed from this channel") and keep the messages they already have,
    read-only. Not for the default channel.

## Lower priority

16. **DECIDED (2026-12-24, built in M7): Push notifications (FCM).** Every message in a channel the user is a member
    of and has notifications on for (default channel included, switchable), only while the app is closed. Payload:
    [wire-format.md](wire-format.md#message-push) (FCM push).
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

## Google Play requirements (2026-12-25)

24. **DECIDED (2026-12-25): Account deletion.** Play requires it in the app and on the web. `deleteAccount` deletes
    the account, its channel memberships (as leaving), its kept messages and its Firebase user; the username becomes
    free; reports are kept 90 days. On the web, `shoutboxapp.com/delete-account` takes a request (phone number and
    username); the operator confirms it is really that person (e.g. by SMS or a call) before deleting, since anyone
    could type someone else's number. Details: [wire-format.md](wire-format.md#deleteaccount).
25. **DECIDED (2026-12-25): Reporting.** Play requires reporting of offensive messages and users in apps with user
    content. `report` (a message or a user, a reason, optional details) is stored for the operator, who reviews reports
    with an admin command on the server; at most 20 per user per day; kept 90 days. Details:
    [wire-format.md](wire-format.md#reports).
26. **DECIDED (2026-12-25): Terms of use.** Shown at `shoutboxapp.com/terms`. The login screen says "By continuing
    you agree to the Terms and Privacy Policy" with links (acceptance by continuing, not stored on the server). Minimum
    age 18. Developer name "Shoutbox", contact `shoutboxsocial@gmail.com`.

## Abuse protection (2026-12-25)

27. **DECIDED (2026-12-25): Send limit.** Nothing stopped one user or a script from flooding a zone (each message goes
    to every member, plus 2 FCM pushes per closed app). Now: a burst of 5 messages, then 1 a second per user, over all
    channels, kept across reconnects; beyond it `sendMessage` gets `RATE_LIMITED` with `details.retryAfter` (ms). Normal
    typing never reaches it. The numbers are easy to change on the server if real use shows they're wrong.

28. **DECIDED (2026-12-25): Push grouping.** Each closed app got 2 FCM pushes per message (data + notification) and
    buzzed for every one: in a busy zone, a buzz per message for everyone. Now one notification per channel, replaced
    by the next (Android tag), at most one every 2 minutes per user and channel: the first message after a quiet
    spell at once, then "4 new messages · asha_k: …". No data push: the app loads what it missed from the history
    when the channel opens, so after a long time away only what the server keeps (24 hours, newest 200 per channel)
    is on the phone. The 2 minutes is one constant on the server (`NoticeQuiet`).

## Zones (2026-12-26)

29. **DECIDED (2026-12-26): Zone editor.** Defined zones (#7) are made by the operator on a map page,
    `shoutboxapp.com/admin/zones`, not a command line. That makes it easier to add many campuses and venues. Search a
    place, then fill its OpenStreetMap outline, draw one or paint cells, and add a margin ring for indoor GPS (#21).
    Overlaps with other zones are shown and refused. Protected by an admin token (a GitHub secret; the editor is off
    without it). After 10 wrong tokens in 10 minutes it refuses everyone for the rest of those 10 minutes. Changes are
    in use at once, with no restart: people get them at their next login. Changing a zone keeps its id and channels;
    retiring a zone takes its area away but keeps its id, so its channels stay readable in "Previous areas". No app
    change: the app already handles zones that appear, change or go away between logins.
