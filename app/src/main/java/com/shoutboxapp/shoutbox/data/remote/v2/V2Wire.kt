package com.shoutboxapp.shoutbox.data.remote.v2

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** Turns envelopes into text and back (docs/api/wire-format.md, "Envelope"). */
object V2Wire {
    val json = Json {
        ignoreUnknownKeys = true // the server may add fields; we ignore what we don't know
        encodeDefaults = false // optional request fields left at null are left out
    }

    /** `{"type": ..., "requestId": ..., "payload": {...}}` */
    fun <Req> encodeRequest(op: Operation<Req, *>, requestId: String, payload: Req): String =
        buildJsonObject {
            put("type", JsonPrimitive(op.type))
            put("requestId", JsonPrimitive(requestId))
            put("payload", json.encodeToJsonElement(op.requestSerializer, payload))
        }.toString()

    /** Reads the envelope of anything the server sends. null if it isn't a JSON object with a `type`. */
    fun decodeFrame(text: String): Frame? =
        try {
            json.decodeFromString(Frame.serializer(), text)
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    /** The payload of a success reply as [Reply], or null if it doesn't fit. A missing payload counts as `{}`. */
    fun <Reply> decodePayload(op: Operation<*, Reply>, frame: Frame): Reply? = decode(frame.payload) {
        json.decodeFromJsonElement(op.replySerializer, it)
    }

    /** A push the app understands, or null for unknown or malformed pushes. */
    fun decodePush(frame: Frame): Push? = when (frame.type) {
        "message" -> decode(frame.payload) { Push.Message(json.decodeFromJsonElement(MessagePush.serializer(), it)) }
        "channelCreated" -> decode(frame.payload) {
            Push.ChannelCreated(json.decodeFromJsonElement(ChannelReply.serializer(), it).channel)
        }
        "channelRemoved" -> decode(frame.payload) {
            Push.ChannelRemoved(json.decodeFromJsonElement(ChannelRemovedPush.serializer(), it))
        }
        "creatorChanged" -> decode(frame.payload) {
            Push.CreatorChanged(json.decodeFromJsonElement(CreatorChangedPush.serializer(), it).channelId)
        }
        "memberJoined" -> decode(frame.payload) { Push.MemberJoined(json.decodeFromJsonElement(MemberPush.serializer(), it)) }
        "memberLeft" -> decode(frame.payload) { Push.MemberLeft(json.decodeFromJsonElement(MemberPush.serializer(), it)) }
        "memberMuted" -> decode(frame.payload) {
            Push.MemberMuted(json.decodeFromJsonElement(MemberMutedPush.serializer(), it))
        }
        "memberUnmuted" -> decode(frame.payload) {
            Push.MemberUnmuted(json.decodeFromJsonElement(MemberUnmutedPush.serializer(), it))
        }
        "removedFromChannel" -> decode(frame.payload) {
            Push.RemovedFromChannel(json.decodeFromJsonElement(ChannelRequest.serializer(), it).channelId)
        }
        else -> null
    }

    private inline fun <T> decode(payload: JsonElement?, read: (JsonElement) -> T): T? =
        try {
            read(payload ?: JsonObject(emptyMap()))
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
}

/**
 * Any message from the server, before its payload is read: a reply (`requestId` set), an error
 * (`type` "error", with `code`), or a push (no `requestId`).
 */
@Serializable
data class Frame(
    val type: String,
    val requestId: String? = null,
    val payload: JsonElement? = null,
    val code: String? = null,
    val message: String? = null,
    /** Extra facts of some errors (MUTED: `mutedUntil`). */
    val details: JsonObject? = null,
) {
    val isError: Boolean get() = type == "error"

    /** `details.mutedUntil` of a MUTED error, or null. */
    val mutedUntil: Long? get() = (details?.get("mutedUntil") as? JsonPrimitive)?.content?.toLongOrNull()
}
