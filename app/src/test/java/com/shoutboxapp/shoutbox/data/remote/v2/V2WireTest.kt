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
    fun `setUsername request`() = assertEncodes(
        Operations.setUsername, "r3", SetUsernameRequest("chaiwala42"),
        """{"type": "setUsername", "requestId": "r3", "payload": {"username": "chaiwala42"}}""",
    )

    @Test
    fun `sendMessage request always carries replyOf`() = assertEncodes(
        Operations.sendMessage, "r12", SendMessageRequest(channelId = "c12", text = "hi", replyOf = null),
        """{"type": "sendMessage", "requestId": "r12", "payload": {"channelId": "c12", "text": "hi", "replyOf": null}}""",
    )

    // ---- Replies ----

    @Test
    fun `userAuth reply`() = assertEquals(
        LoginReply(
            accessToken = "opaque-random-string", accessTokenExpiresAt = 1769000000000, userId = "1234",
            username = null, zoneId = "8a2a1072b59ffff", zoneName = "Connaught Place",
        ),
        reply(
            Operations.userAuth,
            """{"type": "userAuth.ok", "requestId": "r1", "payload": {
              "accessToken": "opaque-random-string", "accessTokenExpiresAt": 1769000000000, "userId": "1234",
              "username": null, "zoneId": "8a2a1072b59ffff", "zoneName": "Connaught Place"}}""",
        ),
    )

    @Test
    fun `tokenAuth reply has no accessToken`() = assertEquals(
        LoginReply(
            accessTokenExpiresAt = 1769000000000, userId = "1234", username = "chaiwala42",
            zoneId = "8a2a1072b59ffff", zoneName = "Connaught Place",
        ),
        reply(
            Operations.tokenAuth,
            """{"type": "tokenAuth.ok", "requestId": "r1", "payload": {
              "accessTokenExpiresAt": 1769000000000, "userId": "1234", "username": "chaiwala42",
              "zoneId": "8a2a1072b59ffff", "zoneName": "Connaught Place"}}""",
        ),
    )

    @Test
    fun `login reply with null zones (until M4) and an unknown extra field`() = assertEquals(
        LoginReply(accessTokenExpiresAt = 5, userId = "7"),
        reply(
            Operations.tokenAuth,
            """{"type":"tokenAuth.ok","requestId":"r1","payload":{"accessTokenExpiresAt":5,"userId":"7",
              "username":null,"zoneId":null,"zoneName":null,"addedLater":true}}""",
        ),
    )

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
    fun `unknown error codes map to UNKNOWN`() {
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.fromWire("MUTED"))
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

    @Test
    fun `unknown push types are ignored`() =
        assertNull(V2Wire.decodePush(V2Wire.decodeFrame("""{"type":"zoneChanged","payload":{}}""")!!))

    @Test
    fun `text that isn't an envelope is rejected`() {
        assertNull(V2Wire.decodeFrame("not json"))
        assertNull(V2Wire.decodeFrame("""{"payload":{}}"""))
        assertNull(V2Wire.decodeFrame("[1,2]"))
    }
}
