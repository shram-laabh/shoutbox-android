package com.shoutboxapp.shoutbox.testing

import com.shoutboxapp.shoutbox.data.remote.FrameTransport
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Plays the backend (docs/api/wire-format.md) in memory, in place of the WebSocket: one zone, its default channel
 * and the custom channels created during the test. It answers at once, records every request ([requests]) and can
 * send pushes ([push]). Only what the instrumented tests use is implemented; anything else gets BAD_REQUEST.
 */
class FakeServer : FrameTransport {
    override val isConnected = MutableStateFlow(false)
    override val incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)

    /** Every request the app sent, parsed: {"type", "requestId", "payload"}. */
    val requests = CopyOnWriteArrayList<JsonObject>()

    /** The user's name on the server; null until `setUsername`, or set by the test for an existing account. */
    @Volatile var username: String? = null

    /** Messages the server keeps, per channel, for `channelHistory` (message objects as in the `message` push). */
    val history = mutableMapOf<String, MutableList<JsonObject>>()

    private val customChannels = CopyOnWriteArrayList<JsonObject>()
    private var nextId = 1

    override fun connect() {
        isConnected.value = true
    }

    override fun disconnect() {
        isConnected.value = false
    }

    override fun reconnectNow() = Unit

    override fun send(text: String): Boolean {
        if (!isConnected.value) return false
        val request = Json.parseToJsonElement(text).jsonObject
        requests += request
        val type = request["type"]!!.jsonPrimitive.content
        val id = request["requestId"]!!.jsonPrimitive.content
        val payload = request["payload"]?.jsonObject ?: JsonObject(emptyMap())
        val reply = answer(type, payload)
        if (reply == null) {
            emit(buildJsonObject {
                put("type", "error"); put("requestId", id); put("code", "BAD_REQUEST"); put("message", "not faked: $type")
            })
        } else {
            emit(buildJsonObject { put("type", "$type.ok"); put("requestId", id); put("payload", reply) })
        }
        return true
    }

    /** Sends a push (no requestId), e.g. a message from someone else. */
    fun push(type: String, payload: JsonObject) = emit(buildJsonObject { put("type", type); put("payload", payload) })

    /** The payloads of the requests of [type] sent so far. */
    fun sent(type: String): List<JsonObject> =
        requests.filter { it["type"]!!.jsonPrimitive.content == type }.map { it["payload"]!!.jsonObject }

    /** A message object as the server sends it. */
    fun message(id: String, channelId: String, sender: String, text: String, time: Long, senderId: String = "77") =
        buildJsonObject {
            put("messageId", id); put("channelId", channelId); put("senderId", senderId)
            put("senderUsername", sender); put("text", text); put("replyOf", JsonNull); put("replyTo", JsonNull)
            put("timestamp", time)
        }

    private fun answer(type: String, p: JsonObject): JsonElement? = when (type) {
        "userAuth", "tokenAuth" -> buildJsonObject {
            if (type == "userAuth") put("accessToken", "access-test")
            put("accessTokenExpiresAt", 4_000_000_000_000)
            put("userId", MY_ID)
            put("username", username?.let(::JsonPrimitive) ?: JsonNull)
            put("zone", zone)
        }
        "setUsername" -> {
            username = p["username"]!!.jsonPrimitive.content
            buildJsonObject { put("username", username) }
        }
        "updateFcmToken", "logout", "setChannelNotifications", "voteMute", "deleteAccount", "report" ->
            JsonObject(emptyMap())
        "listChannels" -> buildJsonObject {
            put("zone", zone)
            put("channels", buildJsonArray { add(defaultChannel); customChannels.forEach { add(it) } })
        }
        "channelHistory" -> {
            val channelId = p["channelId"]!!.jsonPrimitive.content
            buildJsonObject {
                put("channelId", channelId)
                put("messages", buildJsonArray { history[channelId].orEmpty().forEach { add(it) } })
            }
        }
        "sendMessage" -> buildJsonObject {
            put("messageId", "sent-${nextId++}"); put("timestamp", System.currentTimeMillis()); put("recipients", 1)
        }
        "createChannel" -> {
            val channel = buildJsonObject {
                put("channelId", "c${nextId++}"); put("kind", "custom"); put("name", p["name"]!!.jsonPrimitive.content)
                put("memberCount", 1); put("joined", true); put("isCreator", true); put("creatorUsername", username)
                put("creatorPromoted", false); put("notifications", true)
                put("createdAt", System.currentTimeMillis()); put("lastMessageAt", JsonNull)
                put("mutedUntil", JsonNull); put("removedFromChannel", false)
            }
            customChannels += channel
            buildJsonObject { put("channel", channel) }
        }
        else -> null
    }

    private fun emit(frame: JsonObject) {
        incoming.tryEmit(frame.toString())
    }

    companion object {
        const val ZONE_ID = "873da1146ffffff"
        const val DEFAULT_CHANNEL = "$ZONE_ID.0"
        const val MY_ID = "1"

        private val zone = buildJsonObject { put("zoneId", ZONE_ID); put("kind", "default"); put("zoneName", JsonNull) }
        private val defaultChannel = buildJsonObject {
            put("channelId", DEFAULT_CHANNEL); put("kind", "default"); put("name", JsonNull); put("memberCount", 2)
            put("joined", true); put("isCreator", false); put("creatorUsername", JsonNull); put("creatorPromoted", false)
            put("notifications", true); put("createdAt", JsonNull); put("lastMessageAt", JsonNull)
            put("mutedUntil", JsonNull); put("removedFromChannel", false)
        }
    }
}
