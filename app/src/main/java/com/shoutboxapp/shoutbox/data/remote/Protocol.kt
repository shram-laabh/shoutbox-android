package com.shoutboxapp.shoutbox.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/*
 * JSON messages exchanged with the current (v1) backend over the WebSocket.
 * The v2 backend (docs/api/backend-spec.md) will replace these in M2.
 */

/** Sent on connect: tells the server where we are and how to push to us. */
@Serializable
data class RegisterRequest(
    val latitude: Double,
    val longitude: Double,
    @SerialName("fcmtoken") val fcmToken: String,
    val type: String = "token",
)

/** A shout sent by this user. */
@Serializable
data class ChatRequest(
    val username: String,
    val latitude: Double,
    val longitude: Double,
    val message: String,
    val type: String = "chat",
)

/** Messages the server sends us, already parsed. */
sealed interface ServerEvent {
    data class Chat(
        val username: String,
        val message: String,
        val distanceKm: Double,
        val nearbyUsers: Int,
    ) : ServerEvent

    data class NearbyCount(val nearbyUsers: Int) : ServerEvent
}

@Serializable
private data class ChatResponse(
    val username: String,
    val message: String,
    val distance: Double,
    @SerialName("nearusers") val nearUsers: Int,
)

@Serializable
private data class TokenResponse(
    @SerialName("nearusers") val nearUsers: Int,
)

object Protocol {
    private val json = Json {
        encodeDefaults = true    // include the constant "type" field
        ignoreUnknownKeys = true // tolerate extra fields the server adds
    }

    fun encode(request: RegisterRequest): String = json.encodeToString(request)
    fun encode(request: ChatRequest): String = json.encodeToString(request)

    /** Parses a server message, or returns null if it's malformed or of an unknown type. */
    fun parse(text: String): ServerEvent? = try {
        val obj = json.parseToJsonElement(text).jsonObject
        when (obj["typeofresponse"]?.jsonPrimitive?.contentOrNull) {
            "chat" -> json.decodeFromJsonElement<ChatResponse>(obj).let {
                ServerEvent.Chat(it.username, it.message, it.distance, it.nearUsers)
            }
            "token" -> ServerEvent.NearbyCount(json.decodeFromJsonElement<TokenResponse>(obj).nearUsers)
            else -> null
        }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
}
