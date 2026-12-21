# System Architecture & Backend Design Specification

> Source: backend design spec provided by the project owner (2026-11-28).
> Kept verbatim. Client-side gaps and questions live in [open-questions.md](open-questions.md).

## 1. Domain Entities & Business Rules

### Core Entities
`User (U)`, `Message (M)`, `Reply`, `HexGroup (HG)` / `Zone`, `H3_Index`, `Channel (C)`

### System Constraints & Invariants
1. **Users (`U`):** \(U \in [0, 1000]\).
2. **Messages (`M`):**
   * Number of messages per user \(\ge 0\).
   * Every message \(m \in M\) belongs to **exactly one** `User` \(u \in U\), **one** `HexGroup` (`HG`), and **one** `Channel`.
   * Every message might have **at most one** parent message (`replyOf`).
3. **Replies:**
   * A `Reply` is a derivative/type of `Message`.
   * For every `Reply`, there exists **exactly one** parent `Message` \(m \in M\).
   * A `Reply` has the same relationship with `User` as a `Message` (the reply's author and the parent message's author may differ).
4. **HexGroups (`HG`) / Zones & H3 Indexes:**
   * Each `H3_Index` maps to **exactly one** `HexGroup` (`HG`), while one `HexGroup` can encompass **multiple** nearby `H3_Index` values.
   * A `HexGroup` can have multiple users and multiple channels.
5. **Channels (`C`):**
   * Each `Channel` \(c \in C\) belongs to **exactly one** `HexGroup`, and has **exactly one** user as its `creator`.
   * **Channel Types:** A `HexGroup` has two types of channels:
     * **Default Channel:** Exactly **one** per `HexGroup` (`channelID = hexGroup.0`), not created by any user.
     * **Custom Channels:** User-created channels (`channelID = hexGroup.1/2/...`).
   * **User Roles & Limits:**
     * Each user has a role of either `creator` or `participant` with respect to a channel.
     * A user can create **at most 2 channels** at a time.
     * A user can join **any number of channels** at a point in time.
   * **Expiry:** A custom channel has an inactivity expiry time of **4 hours**.

---

## 2. APIs & Internal Queries

### Authentication (`userAuth`)
> **Changed 2026-12-20:** login is by **mobile number + OTP via Firebase Phone Auth**, not `googleID`. Read `googleID`
> below as "Firebase ID token", which the backend verifies with the Firebase Admin SDK to get the phone number.
>
> **Changed 2026-12-21:** exact messages are in [wire-format.md](wire-format.md). Operations below no longer take
> `accessToken`, `token`, `userId` or `user_id` as inputs: the server takes the user from the connection's verified
> login (open-questions #5). No refresh token: the access token lasts 30 days, renewed on each login (#4).

* **Input:** `(googleID / auth_token, lat, log)`
* **Flow:**
  1. `verifyUser(googleID) -> bool`
  2. `assignAccessToken() -> string` (sent back to frontend)
  3. `storeAccessToken()` (stores `accessToken` in in-memory DB and persistent Postgres DB)
  4. Initial message registers `FCMToken` and sets `is_verified = true`.
* **Returns:** `ACK`

### Messaging (`sendMessage`)
* **Input:** `(accessToken, userId, message, channelID)`
* **Internal Logic:**
  * Validate user and check their joining/block timestamp in `channel_vector` (if `timestamp > current_time`, reject the message).
  * Fetch the set of users in the `groupID`/`zoneId` of the sender's respective channel.
  * Dump every `sendMessage` payload to **S3**.
* **Returns:** `ACK` *(P1: include count of how many users received the message in `ACK`)*
* **TBD 1:** Whether coordinates (`lat`, `log`) should also be sent in `create channel`, `sendMessage`, and `join channel` APIs.

### Channel Management
* **`create channel(accessToken, userId, groupID, channel_name)` \(\rightarrow\) `channelID` / `groupID`**
  * Sends *"Out of zone"* if the user is not part of the zone/group.
* **`join channel(accessToken, channelID)` \(\rightarrow\) `ACK`**
* **`leave channel(accessToken, channelID)` \(\rightarrow\) `ACK`**
  * Update `channel_vector` in the `User` data structure.
  * Decrement `channel_members` in `CustomChannel`; if `channel_members == 0`, call `delete_channel()`.
  * If the `channel_creator` leaves, promote the **second-oldest member** to `creator` based on their joining timestamp in `User.channel_vector`.
* **`delete channel(token, channelID)` \(\rightarrow\) `ACK`**
  * If a non-creator attempts deletion, return error: *"Sorry, you are not the creator, you can't delete it."*
  * Update `channel_vector` in the `User` data structure.
  * Return the `channel_id` back to `ChannelRegistrar`.
  * Delete the `CustomChannel` object and remove its mapping from `Zone.custChan`.
* **`list channel(token, H3ID)` \(\rightarrow\) `List<{ groupID, name, number_of_members }>`**
  * Walk through `Zone.custChan` map in the `HexGroup`/`Zone` object and return all active channels.
* **`list members(user_id / token, channel_id)` \(\rightarrow\) `List<Member>`**
  * Return `channel_members` from `CustomChannel`.

### Blocking (`block(blocker, userIDblocked / blockee, channelId)`)
* **Returns:** `ACK`
* **Logic:** Check whether `channelId` is a **custom channel** or the **default channel**:
  1. **Custom Channel (Creator-Controlled):**
     * Check if `blocker == channelCreator`.
     * If **yes**, update the blocked user's timestamp in `User.channel_vector` to `current_time + 30 mins`.
     * If **no**, reject the request and send an error message.
  2. **Default Channel (Vote-Based):**
     * Inspect the target user's `default_channel_block` struct.
     * If `first_vote_timestamp` is **within 10 minutes** of `current_time`, increment `vote_counter`.
     * If `vote_counter > 5`, set their default channel timestamp in `channel_vector` to `current_time + 30 mins`.
     * If `first_vote_timestamp` is **more than 10 minutes ago**, reset `first_vote_timestamp = current_time` and set `vote_counter = 1`.

---

## 3. Data Models & In-Memory Structures

### Conceptual Entities (Schema Level)
```text
User:
  - userID        : int
  - username      : string
  - accessToken   : string

Channel:
  - channelID     : string        // Format: hexGroup.0 (default) or hexGroup.1/2/...
  - type          : ENUM          // DEFAULT | CUSTOM
  - hexGroupID    : string
  - name          : string        // "Default" or <user given name>
  - creator       : userID
  - members       : Set<User>
  - blockedUsers  : Set<User>
  - lastUsed      : dateTime      // (TBD)

HexGroup:
  - hexGroupID    : string
  - H3ID          : Set<H3ID>     // Set of nearby H3 indexes
  - name          : string        // Displayed at top along with channel name
  - channels      : Map<channelID, Channel>

Message:
  - messageID     : int
  - sender        : userID
  - channelID     : string
  - hexGroupID    : string
  - data          : string
  - replyOf       : messageID     // Optional parent message ID
```

### Runtime In-Memory Classes & Directories
```text
class ZoneDirectory:
  - dict : Dictionary<zoneId, Zone>

class Zone:
  - broadcast_queue : GO_CHANNEL
  - custChan        : Dictionary<channelId, CustomChannel>
  - zone_members    : int (atomic [CAS])

class CustomChannel:
  - channel_name    : string
  - channel_members : int (atomic [CAS])
  - creator         : user_id

class ChannelRegistrar:
  - dictionary<zoneId, Queue<int>>   // Available channel IDs (1..256)

class UserDirectory:
  - dict<userId, User>

class UserWSDirectory:
  - dict<userId, WebSocket>

class User:
  - zone_id               : int
  - channel_vector        : Vector<Timestamp>   // Tracks join/block expiry per channel
  - websocket             : ws
  - default_channel_block : DefaultChannelBlock
  - FCMToken              : int / string
  - username              : string
  - is_verified           : bool                // Set after initial auth

class DefaultChannelBlock:
  - first_vote_timestamp  : dateTime
  - vote_counter          : int
```

### Extra Mappings
* `userId` $\rightarrow$ `hexGroup` / `zoneId`
* `channelId` $\rightarrow$ `channelReference` *(TBD)*
* `dict[0][1]` $\rightarrow$ `specificChannel1` *(Zone $\rightarrow$ Channel lookup)*

---

## 4. Database Indexes & Storage (Postgres & S3)

### Postgres Indexes & Mappings
* `H3ID` $\rightarrow$ `zoneid`
* `subid` $\rightarrow$ `userid`
* `userid` $\rightarrow$ `Auth_token`, `Refresh_token`
* **User Table Columns:** `userid`, `lat`, `log`, `zoneid`, `createdat`, `username`, `FCM_token`, `channel_vector`

### Cold Storage
* **S3:** Dump every `sendMessage` event to Amazon S3.

---

## 5. Flows & System Architecture

### Auth Flow
1. Create a WebSocket connection between Frontend and Backend.
2. Check: **"Do we have Auth Token?"**
   * **Branch A (No Token):** Authenticate via Firebase ID token from phone + OTP sign-in (was `googleID`), verify user, assign & store `accessToken`, and return token to client.
   * **Branch B (Has Token):** Validate `accessToken` against in-memory/persistent DB and bind `UserWSDirectory[userId] = ws`.

### Broadcast Architecture Evolution
* **Previous Architecture (`prev. ar`):**
  * User WebSockets (`ws`) spawned goroutines (`go`) into a **single global broadcast channel** (`BC channel`), which fanned out to individual user queues (`notify every user`).
* **Current Architecture (`current arch`):**
  * `n` user WebSockets (`ws`) spawn goroutines (`go`) into **zone-partitioned broadcast channels** (`Zone.broadcast_queue`, scaled by number of active zones).
  * Each zone broadcast channel fans out via goroutines (`go`) to individual user queues (`queue user 1`, `queue user 2`, `queue user 3`), which deliver messages back to each user's WebSocket.

---

## 6. P1 Action Items & Open TBDs

* [ ] **P1:** Include count of users who received the message inside `sendMessage()` `ACK`.
* [ ] **P1:** Implement goroutines cleanup on disconnect / channel expiry.
* [ ] **TBD 1:** Decide whether coordinates (`lat`, `log`) are required in `create channel`, `sendMessage`, and `join channel`.
* [ ] **TBD 2:** Finalize `Channel.lastUsed` tracking for the 4-hour inactivity expiry rule and `channelId -> channelReference` lookup.
