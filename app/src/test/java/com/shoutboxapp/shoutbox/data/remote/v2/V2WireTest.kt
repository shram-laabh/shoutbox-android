package com.shoutboxapp.shoutbox.data.remote.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every request, reply and push example in docs/api/wire-format.md, written and read with the v2 classes. */
class V2WireTest {

    /** Parses [text], with every number as a Double, so 77.2090 and 77.209 compare equal. */
    private fun parse(text: String): JsonElement = normalize(Json.parseToJsonElement(text))

    private fun normalize(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { normalize(it.value) })
        is JsonArray -> JsonArray(e.map(::normalize))
        JsonNull -> e
        is JsonPrimitive -> if (!e.isString && e.doubleOrNull != null) JsonPrimitive(e.doubleOrNull) else e
    }

    private fun <Req> assertEncodes(op: Operation<Req, *>, requestId: String, payload: Req, expected: String) =
        assertEquals(parse(expected), parse(V2Wire.encodeRequest(op, requestId, payload)))

    private fun <Reply> reply(op: Operation<*, Reply>, text: String): Reply? {
        val frame = V2Wire.decodeFrame(text)!!
        assertEquals(op.okType, frame.type)
        return V2Wire.decodePayload(op, frame)
    }

    // ---- Requests ----

    @Test
    fun `userAuth request`() = assertEncodes(
        Operations.userAuth, "r1",
        UserAuthRequest(firebaseIdToken = "eyJhbGciOi...", lat = 28.6139, lng = 77.2090, fcmToken = "dXyz..."),
        """{"type": "userAuth", "requestId": "r1", "payload": {
          "firebaseIdToken": "eyJhbGciOi...", "lat": 28.6139, "lng": 77.2090, "fcmToken": "dXyz..."}}""",
    )

    @Test
    fun `fcmToken is left out when not known yet`() = assertEncodes(
        Operations.tokenAuth, "r1",
        TokenAuthRequest(accessToken = "opaque-random-string", lat = 28.6139, lng = 77.2090),
        """{"type": "tokenAuth", "requestId": "r1", "payload": {
          "accessToken": "opaque-random-string", "lat": 28.6139, "lng": 77.2090}}""",
    )

    @Test
    fun `tokenAuth request`() = assertEncodes(
        Operations.tokenAuth, "r1",
        TokenAuthRequest(accessToken = "opaque-random-string", lat = 28.6139, lng = 77.2090, fcmToken = "dXyz..."),
        """{"type": "tokenAuth", "requestId": "r1", "payload": {
          "accessToken": "opaque-random-string", "lat": 28.6139, "lng": 77.2090, "fcmToken": "dXyz..."}}""",
    )

    @Test
    fun `updateFcmToken request`() = assertEncodes(
        Operations.updateFcmToken, "r7", UpdateFcmTokenRequest("dNew..."),
        """{"type": "updateFcmToken", "requestId": "r7", "payload": {"fcmToken": "dNew..."}}""",
    )

    @Test
    fun `logout request has an empty payload`() = assertEncodes(
        Operations.logout, "r9", Empty,
        """{"type": "logout", "requestId": "r9", "payload": {}}""",
    )

    @Test
    fun `deleteAccount request has an empty payload`() = assertEncodes(
        Operations.deleteAccount, "r10", Empty,
        """{"type": "deleteAccount", "requestId": "r10", "payload": {}}""",
    )

    @Test
    fun `report request`() = assertEncodes(
        Operations.report, "r40",
        ReportRequest("88", "m990", ReportReason.HARASSMENT.wire, "keeps insulting people"),
        """{"type": "report", "requestId": "r40", "payload": {
          "userId": "88", "messageId": "m990", "reason": "harassment", "details": "keeps insulting people"}}""",
    )

    @Test
    fun `report of a user always carries messageId, and no details when there are none`() = assertEncodes(
        Operations.report, "r41", ReportRequest("88", null, ReportReason.SPAM.wire),
        """{"type": "report", "requestId": "r41", "payload": {"userId": "88", "messageId": null, "reason": "spam"}}""",
    )

    @Test
    fun `setUsername request`() = assertEncodes(
        Operations.setUsername, "r3", SetUsernameRequest("chaiwala42"),
        """{"type": "setUsername", "requestId": "r3", "payload": {"username": "chaiwala42"}}""",
    )

    @Test
    fun `sendMessage request always carries replyOf`() = assertEncodes(
        Operations.sendMessage, "r12", SendMessageRequest(channelId = "c12", text = "hi", replyOf = null),
        """{"type": "sendMessage", "requestId": "r12", "payload": {"channelId": "c12", "text": "hi", "replyOf": null}}""",
    )

    @Test
    fun `listChannels request`() = assertEncodes(
        Operations.listChannels, "r4", ListChannelsRequest(lat = 28.6139, lng = 77.2090),
        """{"type": "listChannels", "requestId": "r4", "payload": {"lat": 28.6139, "lng": 77.2090}}""",
    )

    @Test
    fun `createChannel request`() = assertEncodes(
        Operations.createChannel, "r5", CreateChannelRequest("Cricket tonight"),
        """{"type": "createChannel", "requestId": "r5", "payload": {"name": "Cricket tonight"}}""",
    )

    @Test
    fun `channel requests by id`() {
        val id = ChannelRequest("c1043")
        assertEncodes(Operations.joinChannel, "r6", id,
            """{"type": "joinChannel", "requestId": "r6", "payload": {"channelId": "c1043"}}""")
        assertEncodes(Operations.leaveChannel, "r7", id,
            """{"type": "leaveChannel", "requestId": "r7", "payload": {"channelId": "c1043"}}""")
        assertEncodes(Operations.deleteChannel, "r8", id,
            """{"type": "deleteChannel", "requestId": "r8", "payload": {"channelId": "c1043"}}""")
        assertEncodes(Operations.channelMembers, "r9", id,
            """{"type": "channelMembers", "requestId": "r9", "payload": {"channelId": "c1043"}}""")
    }

    @Test
    fun `setChannelNotifications request`() = assertEncodes(
        Operations.setChannelNotifications, "r10", SetChannelNotificationsRequest("c1043", enabled = false),
        """{"type": "setChannelNotifications", "requestId": "r10", "payload": {"channelId": "c1043", "enabled": false}}""",
    )

    // ---- Replies ----

    @Test
    fun `userAuth reply`() = assertEquals(
        LoginReply(
            accessToken = "opaque-random-string", accessTokenExpiresAt = 1769000000000, userId = "1234",
            username = null, zone = Zone("872a1072bffffff", Zone.KIND_DEFAULT, zoneName = null),
        ),
        reply(
            Operations.userAuth,
            """{"type": "userAuth.ok", "requestId": "r1", "payload": {
              "accessToken": "opaque-random-string", "accessTokenExpiresAt": 1769000000000, "userId": "1234",
              "username": null, "zone": {"zoneId": "872a1072bffffff", "kind": "default", "zoneName": null}}}""",
        ),
    )

    @Test
    fun `tokenAuth reply has no accessToken`() = assertEquals(
        LoginReply(
            accessTokenExpiresAt = 1769000000000, userId = "1234", username = "chaiwala42",
            zone = Zone("d7", Zone.KIND_DEFINED, "IIT Delhi Main Building"),
        ),
        reply(
            Operations.tokenAuth,
            """{"type": "tokenAuth.ok", "requestId": "r1", "payload": {
              "accessTokenExpiresAt": 1769000000000, "userId": "1234", "username": "chaiwala42",
              "zone": {"zoneId": "d7", "kind": "defined", "zoneName": "IIT Delhi Main Building"}}}""",
        ),
    )

    @Test
    fun `login reply with an unknown extra field`() = assertEquals(
        LoginReply(accessTokenExpiresAt = 5, userId = "7", zone = Zone("z", "default")),
        reply(
            Operations.tokenAuth,
            """{"type":"tokenAuth.ok","requestId":"r1","payload":{"accessTokenExpiresAt":5,"userId":"7",
              "username":null,"zone":{"zoneId":"z","kind":"default","zoneName":null},"addedLater":true}}""",
        ),
    )

    @Test
    fun `default channel ids`() {
        assertEquals("872a1072bffffff.0", Zone("872a1072bffffff", "default").defaultChannelId)
        assertEquals("d7.0", defaultChannelId("d7"))
        assertEquals("d7", zoneOfDefaultChannel("d7.0"))
        assertNull(zoneOfDefaultChannel("c1043"))
    }

    @Test
    fun `empty replies`() {
        assertEquals(Empty, reply(Operations.updateFcmToken, """{"type": "updateFcmToken.ok", "requestId": "r7", "payload": {}}"""))
        assertEquals(Empty, reply(Operations.logout, """{"type": "logout.ok", "requestId": "r9"}"""))
    }

    @Test
    fun `setUsername reply`() = assertEquals(
        SetUsernameReply("chaiwala42"),
        reply(Operations.setUsername, """{"type": "setUsername.ok", "requestId": "r3", "payload": {"username": "chaiwala42"}}"""),
    )

    @Test
    fun `sendMessage reply`() = assertEquals(
        SendMessageReply(messageId = "m981", timestamp = 1769000000000, recipients = 3),
        reply(
            Operations.sendMessage,
            """{"type": "sendMessage.ok", "requestId": "r12", "payload": {
              "messageId": "m981", "timestamp": 1769000000000, "recipients": 3}}""",
        ),
    )

    private val channelJson = """{"channelId": "c1043", "kind": "custom", "name": "Cricket tonight", "memberCount": 12,
      "joined": true, "isCreator": false, "creatorUsername": "chaiwala42", "creatorPromoted": false,
      "notifications": true, "createdAt": 1769000000000, "lastMessageAt": 1769000500000}"""

    private val channel = ChannelInfo(
        channelId = "c1043", kind = ChannelInfo.KIND_CUSTOM, name = "Cricket tonight", memberCount = 12, joined = true,
        isCreator = false, creatorUsername = "chaiwala42", creatorPromoted = false, notifications = true,
        createdAt = 1769000000000, lastMessageAt = 1769000500000,
    )

    /** As wire-format describes the default channel: no name, creator or creation time. */
    private val defaultChannelJson = """{"channelId": "872a1072bffffff.0", "kind": "default", "name": null,
      "memberCount": 40, "joined": true, "isCreator": false, "creatorUsername": null, "creatorPromoted": false,
      "notifications": true, "createdAt": null, "lastMessageAt": null}"""

    @Test
    fun `listChannels reply`() = assertEquals(
        ListChannelsReply(
            zone = Zone("872a1072bffffff", Zone.KIND_DEFAULT),
            channels = listOf(
                ChannelInfo(
                    channelId = "872a1072bffffff.0", kind = ChannelInfo.KIND_DEFAULT, memberCount = 40, joined = true,
                    notifications = true,
                ),
                channel,
            ),
        ),
        reply(
            Operations.listChannels,
            """{"type": "listChannels.ok", "requestId": "r4", "payload": {
              "zone": {"zoneId": "872a1072bffffff", "kind": "default", "zoneName": null},
              "channels": [$defaultChannelJson, $channelJson]}}""",
        ),
    )

    @Test
    fun `createChannel and joinChannel replies`() {
        assertEquals(
            ChannelReply(channel),
            reply(Operations.createChannel, """{"type": "createChannel.ok", "requestId": "r5", "payload": {"channel": $channelJson}}"""),
        )
        assertEquals(
            ChannelReply(channel),
            reply(Operations.joinChannel, """{"type": "joinChannel.ok", "requestId": "r6", "payload": {"channel": $channelJson}}"""),
        )
    }

    @Test
    fun `leave, delete and notification replies are empty`() {
        assertEquals(Empty, reply(Operations.leaveChannel, """{"type": "leaveChannel.ok", "requestId": "r7", "payload": {}}"""))
        assertEquals(Empty, reply(Operations.deleteChannel, """{"type": "deleteChannel.ok", "requestId": "r8", "payload": {}}"""))
        assertEquals(
            Empty,
            reply(Operations.setChannelNotifications, """{"type": "setChannelNotifications.ok", "requestId": "r10", "payload": {}}"""),
        )
    }

    @Test
    fun `channelMembers reply`() = assertEquals(
        ChannelMembersReply(
            channelId = "c1043", memberCount = 12,
            members = listOf(
                ChannelMember("1234", "chaiwala42", isCreator = true, joinedAt = 1769000000000),
                ChannelMember("88", "asha_k", isCreator = false, joinedAt = 1769000100000),
            ),
        ),
        reply(
            Operations.channelMembers,
            """{"type": "channelMembers.ok", "requestId": "r9", "payload": {
              "channelId": "c1043", "memberCount": 12, "members": [
                {"userId": "1234", "username": "chaiwala42", "isCreator": true, "joinedAt": 1769000000000},
                {"userId": "88", "username": "asha_k", "isCreator": false, "joinedAt": 1769000100000}]}}""",
        ),
    )

    @Test
    fun `channelMembers of the default channel has only the count`() = assertEquals(
        ChannelMembersReply(channelId = "872a1072bffffff.0", memberCount = 40, members = null),
        reply(
            Operations.channelMembers,
            """{"type":"channelMembers.ok","requestId":"r9","payload":{"channelId":"872a1072bffffff.0",
              "memberCount":40,"members":null}}""",
        ),
    )

    @Test
    fun `reply missing a required field can't be read`() =
        assertNull(reply(Operations.sendMessage, """{"type":"sendMessage.ok","requestId":"r12","payload":{"timestamp":1}}"""))

    // ---- Errors ----

    @Test
    fun `error reply`() {
        val frame = V2Wire.decodeFrame(
            """{"type": "error", "requestId": "r42", "code": "USERNAME_TAKEN", "message": "taken"}""",
        )!!
        assertTrue(frame.isError)
        assertEquals("r42", frame.requestId)
        assertEquals(ErrorCode.USERNAME_TAKEN, ErrorCode.fromWire(frame.code))
    }

    @Test
    fun `error not tied to a request`() {
        val frame = V2Wire.decodeFrame("""{"type":"error","requestId":null,"code":"BAD_REQUEST","message":"bad JSON"}""")!!
        assertTrue(frame.isError)
        assertNull(frame.requestId)
    }

    @Test
    fun `every error code in wire-format is known`() {
        val codes = listOf(
            "BAD_REQUEST", "NOT_AUTHENTICATED", "ALREADY_AUTHENTICATED", "FIREBASE_TOKEN_INVALID", "TOKEN_INVALID",
            "USERNAME_REQUIRED", "USERNAME_TAKEN", "USERNAME_INVALID", "USERNAME_ALREADY_SET", "NOT_IN_CHANNEL",
            "OUT_OF_ZONE", "CHANNEL_NOT_FOUND", "CHANNEL_NAME_INVALID", "CHANNEL_NAME_TAKEN", "CHANNEL_LIMIT_REACHED",
            "ZONE_FULL", "NOT_CREATOR", "CANNOT_LEAVE_DEFAULT", "CANNOT_DELETE_DEFAULT", "INTERNAL",
            "MUTED", "CUSTOM_CHANNEL_ONLY", "DEFAULT_CHANNEL_ONLY", "USER_NOT_IN_CHANNEL", "USER_NOT_IN_ZONE",
            "CANNOT_TARGET_SELF", "REMOVED_FROM_CHANNEL", "REPLY_NOT_FOUND", "USER_NOT_FOUND", "REPORT_LIMIT_REACHED",
            "RATE_LIMITED",
        )
        codes.forEach { assertEquals(it, ErrorCode.fromWire(it).name) }
    }

    @Test
    fun `RATE_LIMITED error with retryAfter in details`() {
        val frame = V2Wire.decodeFrame(
            """{"type": "error", "requestId": "r12", "code": "RATE_LIMITED", "message": "sending too fast",
              "details": {"retryAfter": 800}}""",
        )!!
        assertTrue(frame.isError)
        assertEquals(ErrorCode.RATE_LIMITED, ErrorCode.fromWire(frame.code))
    }

    @Test
    fun `unknown error codes map to UNKNOWN`() {
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.fromWire("SOMETHING_NEW"))
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.fromWire(null))
    }

    // ---- Pushes ----

    @Test
    fun `message push`() = assertEquals(
        Push.Message(
            MessagePush(
                messageId = "m981", channelId = "c12", senderId = "1234", senderUsername = "chaiwala42",
                text = "hi", replyOf = null, timestamp = 1769000000000,
            ),
        ),
        V2Wire.decodePush(
            V2Wire.decodeFrame(
                """{"type": "message", "payload": {"messageId": "m981", "channelId": "c12", "senderId": "1234",
                  "senderUsername": "chaiwala42", "text": "hi", "replyOf": null, "timestamp": 1769000000000}}""",
            )!!,
        ),
    )

    private fun push(text: String) = V2Wire.decodePush(V2Wire.decodeFrame(text)!!)

    @Test
    fun `channel pushes`() {
        assertEquals(
            Push.ChannelCreated(channel),
            push("""{"type": "channelCreated", "payload": {"channel": $channelJson}}"""),
        )
        assertEquals(
            Push.ChannelRemoved(ChannelRemovedPush("c1043", ChannelRemovedPush.REASON_DELETED)),
            push("""{"type": "channelRemoved", "payload": {"channelId": "c1043", "reason": "deleted"}}"""),
        )
        assertEquals(
            Push.CreatorChanged("c1043"),
            push("""{"type": "creatorChanged", "payload": {"channelId": "c1043"}}"""),
        )
        assertEquals(
            Push.MemberJoined(MemberPush("c1043", "88", "asha_k", 13)),
            push("""{"type": "memberJoined", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k", "memberCount": 13}}"""),
        )
        assertEquals(
            Push.MemberLeft(MemberPush("c1043", "88", "asha_k", 12)),
            push("""{"type": "memberLeft", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k", "memberCount": 12}}"""),
        )
    }

    @Test
    fun `a malformed channel push is ignored`() =
        assertNull(push("""{"type": "channelRemoved", "payload": {"reason": "deleted"}}"""))

    @Test
    fun `unknown push types are ignored`() =
        assertNull(V2Wire.decodePush(V2Wire.decodeFrame("""{"type":"zoneChanged","payload":{}}""")!!))

    @Test
    fun `text that isn't an envelope is rejected`() {
        assertNull(V2Wire.decodeFrame("not json"))
        assertNull(V2Wire.decodeFrame("""{"payload":{}}"""))
        assertNull(V2Wire.decodeFrame("[1,2]"))
    }

    // ---- Moderation ----

    @Test
    fun `moderation requests`() {
        val target = MemberRequest("c1043", "88")
        assertEncodes(Operations.muteMember, "r20", target,
            """{"type": "muteMember", "requestId": "r20", "payload": {"channelId": "c1043", "userId": "88"}}""")
        assertEncodes(Operations.unmuteMember, "r21", target,
            """{"type": "unmuteMember", "requestId": "r21", "payload": {"channelId": "c1043", "userId": "88"}}""")
        assertEncodes(Operations.voteMute, "r22", MemberRequest("872a1072bffffff.0", "88"),
            """{"type": "voteMute", "requestId": "r22", "payload": {"channelId": "872a1072bffffff.0", "userId": "88"}}""")
        assertEncodes(Operations.removeMember, "r23", target,
            """{"type": "removeMember", "requestId": "r23", "payload": {"channelId": "c1043", "userId": "88"}}""")
    }

    @Test
    fun `moderation replies`() {
        assertEquals(
            MuteReply(1769001900000),
            reply(Operations.muteMember, """{"type": "muteMember.ok", "requestId": "r20", "payload": {"mutedUntil": 1769001900000}}"""),
        )
        assertEquals(Empty, reply(Operations.unmuteMember, """{"type": "unmuteMember.ok", "requestId": "r21", "payload": {}}"""))
        assertEquals(Empty, reply(Operations.voteMute, """{"type": "voteMute.ok", "requestId": "r22", "payload": {}}"""))
        assertEquals(Empty, reply(Operations.removeMember, """{"type": "removeMember.ok", "requestId": "r23", "payload": {}}"""))
    }

    @Test
    fun `MUTED error carries mutedUntil in details`() {
        val frame = V2Wire.decodeFrame(
            """{"type": "error", "requestId": "r42", "code": "MUTED", "message": "…", "details": {"mutedUntil": 1769001800000}}""",
        )!!
        assertEquals(ErrorCode.MUTED, ErrorCode.fromWire(frame.code))
        assertEquals(1769001800000, frame.mutedUntil)
        assertNull(V2Wire.decodeFrame("""{"type":"error","requestId":"r1","code":"BAD_REQUEST","message":"x"}""")!!.mutedUntil)
    }

    @Test
    fun `channel object with a mute and a removal`() {
        val c = V2Wire.json.decodeFromString(ChannelInfo.serializer(),
            channelJson.dropLast(1) + ""","mutedUntil": 1769001900000, "removedFromChannel": true}""")
        assertEquals(1769001900000, c.mutedUntil)
        assertTrue(c.removedFromChannel)
        assertNull("defaults when missing", channel.mutedUntil)
    }

    @Test
    fun `channelMembers reply with a muted member`() = assertEquals(
        listOf(
            ChannelMember("1234", "chaiwala42", isCreator = true, joinedAt = 1769000000000, mutedUntil = null),
            ChannelMember("88", "asha_k", isCreator = false, joinedAt = 1769000100000, mutedUntil = 1769001900000),
        ),
        reply(
            Operations.channelMembers,
            """{"type": "channelMembers.ok", "requestId": "r9", "payload": {"channelId": "c1043", "memberCount": 12, "members": [
              {"userId": "1234", "username": "chaiwala42", "isCreator": true, "joinedAt": 1769000000000, "mutedUntil": null},
              {"userId": "88", "username": "asha_k", "isCreator": false, "joinedAt": 1769000100000, "mutedUntil": 1769001900000}]}}""",
        )!!.members,
    )

    @Test
    fun `moderation pushes`() {
        assertEquals(
            Push.MemberMuted(MemberMutedPush("c1043", "88", "asha_k", 1769001900000, MemberMutedPush.BY_CREATOR)),
            push("""{"type": "memberMuted", "payload": {
              "channelId": "c1043", "userId": "88", "username": "asha_k", "mutedUntil": 1769001900000, "by": "creator"}}"""),
        )
        assertEquals(
            Push.MemberUnmuted(MemberUnmutedPush("c1043", "88", "asha_k")),
            push("""{"type": "memberUnmuted", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k"}}"""),
        )
        assertEquals(
            Push.RemovedFromChannel("c1043"),
            push("""{"type": "removedFromChannel", "payload": {"channelId": "c1043"}}"""),
        )
        assertEquals(
            Push.MemberLeft(MemberPush("c1043", "88", "asha_k", 11, MemberPush.REASON_REMOVED)),
            push("""{"type": "memberLeft", "payload": {"channelId": "c1043", "userId": "88", "username": "asha_k",
              "memberCount": 11, "reason": "removed"}}"""),
        )
    }

    // ---- History ----

    @Test
    fun `channelHistory request always carries after`() {
        assertEncodes(Operations.channelHistory, "r30", ChannelHistoryRequest("c12", "m981"),
            """{"type": "channelHistory", "requestId": "r30", "payload": {"channelId": "c12", "after": "m981"}}""")
        assertEncodes(Operations.channelHistory, "r30", ChannelHistoryRequest("c12", null),
            """{"type": "channelHistory", "requestId": "r30", "payload": {"channelId": "c12", "after": null}}""")
    }

    @Test
    fun `channelHistory reply`() = assertEquals(
        ChannelHistoryReply(
            "c12",
            listOf(
                MessagePush(
                    "m990", "c12", "88", "asha_k", "count me in", replyOf = "m981", timestamp = 1769000060000,
                    replyTo = ReplyQuote("m981", "1234", "chaiwala42", "hi"),
                ),
            ),
        ),
        reply(
            Operations.channelHistory,
            """{"type": "channelHistory.ok", "requestId": "r30", "payload": {
              "channelId": "c12",
              "messages": [
                {"messageId": "m990", "channelId": "c12", "senderId": "88", "senderUsername": "asha_k", "text": "count me in",
                 "replyOf": "m981",
                 "replyTo": {"messageId": "m981", "senderId": "1234", "senderUsername": "chaiwala42", "text": "hi"},
                 "timestamp": 1769000060000}
              ]}}""",
        ),
    )

    @Test
    fun `reply push`() = assertEquals(
        Push.Message(
            MessagePush(
                messageId = "m990", channelId = "c12", senderId = "88", senderUsername = "asha_k", text = "count me in",
                replyOf = "m981", timestamp = 1769000060000, replyTo = ReplyQuote("m981", "1234", "chaiwala42", "hi"),
            ),
        ),
        push(
            """{"type": "message", "payload": {
              "messageId": "m990", "channelId": "c12", "senderId": "88", "senderUsername": "asha_k",
              "text": "count me in", "replyOf": "m981",
              "replyTo": {"messageId": "m981", "senderId": "1234", "senderUsername": "chaiwala42", "text": "hi"},
              "timestamp": 1769000060000}}""",
        ),
    )
}
