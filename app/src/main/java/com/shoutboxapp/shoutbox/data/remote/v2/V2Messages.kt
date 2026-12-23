package com.shoutboxapp.shoutbox.data.remote.v2

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/*
 * Protocol v2 payloads, one class per JSON object in docs/api/wire-format.md.
 * Field names match the JSON exactly (camelCase), so no @SerialName is needed.
 *
 * Optional request fields have a default of null and are left out of the JSON when null.
 * Reply and push fields the server may leave out or send as null also default to null.
 */

// ---- Requests (app → server) ----

@Serializable
data class UserAuthRequest(
    val firebaseIdToken: String,
    val lat: Double,
    val lng: Double,
    val fcmToken: String? = null,
)

@Serializable
data class TokenAuthRequest(
    val accessToken: String,
    val lat: Double,
    val lng: Double,
    val fcmToken: String? = null,
)

@Serializable
data class UpdateFcmTokenRequest(val fcmToken: String)

@Serializable
data class SetUsernameRequest(val username: String)

@Serializable
data class SendMessageRequest(
    val channelId: String,
    val text: String,
    /** messageId of the message this replies to. Always sent, as null when it isn't a reply. */
    val replyOf: String?,
)

/** `{}`: the payload of `logout`, and of the `updateFcmToken.ok` / `logout.ok` replies. */
@Serializable
data object Empty

// ---- Replies (server → app) ----

/** Payload of `userAuth.ok` and `tokenAuth.ok`. Only `userAuth.ok` carries [accessToken]. */
@Serializable
data class LoginReply(
    val accessToken: String? = null,
    val accessTokenExpiresAt: Long,
    val userId: String,
    /** null until the user has chosen one with `setUsername`. */
    val username: String? = null,
    /** null until zones exist (M4). */
    val zoneId: String? = null,
    val zoneName: String? = null,
)

@Serializable
data class SetUsernameReply(val username: String)

@Serializable
data class SendMessageReply(
    val messageId: String,
    val timestamp: Long,
    val recipients: Int? = null,
)

// ---- Pushes (server → app, no requestId) ----

/** Payload of the `message` push. The sender gets its own copy too, after `sendMessage.ok`. */
@Serializable
data class MessagePush(
    val messageId: String,
    val channelId: String,
    val senderId: String,
    val senderUsername: String,
    val text: String,
    val replyOf: String? = null,
    /** Server time, epoch milliseconds. Sort by this, never by the phone's clock. */
    val timestamp: Long,
)

/** A push from the server that the app understands. Unknown push types are dropped (wire-format: ignore what you don't know). */
sealed interface Push {
    data class Message(val message: MessagePush) : Push
}

// ---- Operations: which request type goes with which reply ----

/**
 * One request/reply pair: its `type` and how to read and write its payloads.
 * Use the ones in [Operations] with [V2Client.call].
 */
class Operation<Req, Reply>(
    val type: String,
    val requestSerializer: KSerializer<Req>,
    val replySerializer: KSerializer<Reply>,
) {
    /** The success reply's type, e.g. `userAuth.ok`. */
    val okType: String get() = "$type.ok"
}

object Operations {
    val userAuth = Operation("userAuth", UserAuthRequest.serializer(), LoginReply.serializer())
    val tokenAuth = Operation("tokenAuth", TokenAuthRequest.serializer(), LoginReply.serializer())
    val updateFcmToken = Operation("updateFcmToken", UpdateFcmTokenRequest.serializer(), Empty.serializer())
    val logout = Operation("logout", Empty.serializer(), Empty.serializer())
    val setUsername = Operation("setUsername", SetUsernameRequest.serializer(), SetUsernameReply.serializer())
    val sendMessage = Operation("sendMessage", SendMessageRequest.serializer(), SendMessageReply.serializer())
}

/** Channel used until zones and channels exist (M4): everyone within 5 km. */
const val NEARBY_CHANNEL_ID = "nearby"

// ---- Errors ----

/** The `code` of an `error` reply. [UNKNOWN] covers codes added on the server later. */
enum class ErrorCode {
    BAD_REQUEST,
    NOT_AUTHENTICATED,
    ALREADY_AUTHENTICATED,
    FIREBASE_TOKEN_INVALID,
    TOKEN_INVALID,
    USERNAME_REQUIRED,
    USERNAME_TAKEN,
    USERNAME_INVALID,
    USERNAME_ALREADY_SET,
    NOT_IN_CHANNEL,
    INTERNAL,
    UNKNOWN;

    companion object {
        fun fromWire(code: String?): ErrorCode = entries.firstOrNull { it.name == code } ?: UNKNOWN
    }
}

/** Why a [V2Client.call] didn't succeed. */
sealed interface V2Error {
    /** The server answered with an `error` reply. */
    data class Server(val code: ErrorCode, val message: String?) : V2Error

    /** There was no open connection to send the request on. */
    data object NotConnected : V2Error

    /** The connection dropped before the reply arrived. */
    data object ConnectionLost : V2Error

    /** No reply in time. */
    data object Timeout : V2Error

    /** A reply arrived but couldn't be read (wrong type or shape). Points to an app/server mismatch. */
    data object BadReply : V2Error
}

/** The outcome of a [V2Client.call]: the reply payload, or why there isn't one. */
sealed interface V2Result<out T> {
    data class Ok<T>(val value: T) : V2Result<T>
    data class Failed(val error: V2Error) : V2Result<Nothing>
}
