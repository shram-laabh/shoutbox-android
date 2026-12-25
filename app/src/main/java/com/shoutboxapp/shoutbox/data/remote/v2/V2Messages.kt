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

@Serializable
data class ListChannelsRequest(val lat: Double, val lng: Double)

@Serializable
data class CreateChannelRequest(val name: String)

/** `{"channelId": ...}`: the payload of `joinChannel`, `leaveChannel`, `deleteChannel` and `channelMembers`. */
@Serializable
data class ChannelRequest(val channelId: String)

@Serializable
data class SetChannelNotificationsRequest(val channelId: String, val enabled: Boolean)

/** `channelHistory`: the messages newer than [after] (a messageId; null for everything the server keeps). */
@Serializable
data class ChannelHistoryRequest(val channelId: String, val after: String?)

/**
 * `report` (wire-format.md "Reports"): [userId] is reported, for message [messageId] or (null) as a user. [reason] is
 * one of [ReportReason]'s wire names; [details] optional, at most 500 characters.
 */
@Serializable
data class ReportRequest(val userId: String, val messageId: String?, val reason: String, val details: String? = null)

/** Why something is reported; [wire] is the `reason` sent. */
enum class ReportReason(val wire: String) {
    SPAM("spam"), HARASSMENT("harassment"), HATE("hate"), SEXUAL("sexual"), VIOLENCE("violence"), OTHER("other")
}

/** `{"channelId", "userId"}`: the payload of `muteMember`, `unmuteMember`, `voteMute` and `removeMember`. */
@Serializable
data class MemberRequest(val channelId: String, val userId: String)

/** `{}`: the payload of `logout`, and of the `updateFcmToken.ok` / `logout.ok` replies. */
@Serializable
data object Empty

// ---- Shared objects ----

/** A zone (wire-format.md "Zones"): a resolution-7 H3 cell ([KIND_DEFAULT]) or a defined place ([KIND_DEFINED]). */
@Serializable
data class Zone(
    val zoneId: String,
    val kind: String,
    /** The place's name for a defined zone; null for a default zone (the app shows "Nearby"). */
    val zoneName: String? = null,
) {
    /** This zone's default channel. */
    val defaultChannelId: String get() = defaultChannelId(zoneId)

    companion object {
        const val KIND_DEFAULT = "default"
        const val KIND_DEFINED = "defined"
    }
}

/** The channel object (wire-format.md "Channel object"), as seen by this user. */
@Serializable
data class ChannelInfo(
    val channelId: String,
    /** [KIND_DEFAULT] or [KIND_CUSTOM]. */
    val kind: String,
    /** null for the default channel. */
    val name: String? = null,
    val memberCount: Int = 0,
    val joined: Boolean = false,
    val isCreator: Boolean = false,
    val creatorUsername: String? = null,
    /** The creator took over after the previous one left. */
    val creatorPromoted: Boolean = false,
    val notifications: Boolean = false,
    /** null for the default channel. */
    val createdAt: Long? = null,
    val lastMessageAt: Long? = null,
    /** When this user's mute here ends (server time, epoch ms); null when not muted. */
    val mutedUntil: Long? = null,
    /** The creator removed this user: they can't join again while the channel exists. */
    val removedFromChannel: Boolean = false,
) {
    companion object {
        const val KIND_DEFAULT = "default"
        const val KIND_CUSTOM = "custom"
    }
}

@Serializable
data class ChannelMember(
    val userId: String,
    val username: String,
    val isCreator: Boolean = false,
    val joinedAt: Long,
    /** When their mute ends; null when not muted. */
    val mutedUntil: Long? = null,
)

// ---- Replies (server → app) ----

/** Payload of `userAuth.ok` and `tokenAuth.ok`. Only `userAuth.ok` carries [accessToken]. */
@Serializable
data class LoginReply(
    val accessToken: String? = null,
    val accessTokenExpiresAt: Long,
    val userId: String,
    /** null until the user has chosen one with `setUsername`. */
    val username: String? = null,
    /** The zone for this connection; it doesn't change until the next login. */
    val zone: Zone? = null,
)

@Serializable
data class SetUsernameReply(val username: String)

@Serializable
data class SendMessageReply(
    val messageId: String,
    val timestamp: Long,
    val recipients: Int? = null,
)

@Serializable
data class ListChannelsReply(
    val zone: Zone,
    /** The default channel first, then the custom channels, newest first. */
    val channels: List<ChannelInfo>,
)

/** `{"channel": ...}`: `createChannel.ok`, `joinChannel.ok`, and the `channelCreated` push. */
@Serializable
data class ChannelReply(val channel: ChannelInfo)

/** Payload of `channelHistory.ok`: the same objects as the `message` push, oldest first, at most 200. */
@Serializable
data class ChannelHistoryReply(val channelId: String, val messages: List<MessagePush>)

/** Payload of `muteMember.ok`. */
@Serializable
data class MuteReply(val mutedUntil: Long)

@Serializable
data class ChannelMembersReply(
    val channelId: String,
    val memberCount: Int,
    /** In the order they joined; null for the default channel (only the count is shared). */
    val members: List<ChannelMember>? = null,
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
    /** For a reply: the original as the server had it (its first 100 characters), else null. */
    val replyTo: ReplyQuote? = null,
)

/** What a reply shows of the message it answers; the server copies it, so it's there even without the original. */
@Serializable
data class ReplyQuote(
    val messageId: String,
    val senderId: String,
    val senderUsername: String,
    /** The first 100 characters, "…" added if it was longer. */
    val text: String,
)

@Serializable
data class ChannelRemovedPush(
    val channelId: String,
    /** [REASON_DELETED] or [REASON_EXPIRED]. */
    val reason: String,
) {
    companion object {
        const val REASON_DELETED = "deleted"
        const val REASON_EXPIRED = "expired"
    }
}

/** `{"channelId": ...}`: the `creatorChanged` push (to the new creator only). */
@Serializable
data class CreatorChangedPush(val channelId: String)

/** Payload of `memberJoined` and `memberLeft`. */
@Serializable
data class MemberPush(
    val channelId: String,
    val userId: String,
    val username: String,
    /** The member count after the change. */
    val memberCount: Int,
    /** memberLeft only: [REASON_LEFT], or [REASON_REMOVED] by the creator. */
    val reason: String? = null,
) {
    companion object {
        const val REASON_LEFT = "left"
        const val REASON_REMOVED = "removed"
    }
}

/** Payload of the `memberMuted` push. */
@Serializable
data class MemberMutedPush(
    val channelId: String,
    val userId: String,
    val username: String,
    val mutedUntil: Long,
    /** [BY_CREATOR] or [BY_VOTE]. */
    val by: String,
) {
    companion object {
        const val BY_CREATOR = "creator"
        const val BY_VOTE = "vote"
    }
}

/** Payload of the `memberUnmuted` push. */
@Serializable
data class MemberUnmutedPush(val channelId: String, val userId: String, val username: String)

/** A push from the server that the app understands. Unknown push types are dropped (wire-format: ignore what you don't know). */
sealed interface Push {
    data class Message(val message: MessagePush) : Push
    data class ChannelCreated(val channel: ChannelInfo) : Push
    data class ChannelRemoved(val removed: ChannelRemovedPush) : Push
    data class CreatorChanged(val channelId: String) : Push
    data class MemberJoined(val member: MemberPush) : Push
    data class MemberLeft(val member: MemberPush) : Push
    data class MemberMuted(val muted: MemberMutedPush) : Push
    data class MemberUnmuted(val unmuted: MemberUnmutedPush) : Push

    /** The creator removed this user from [channelId]. */
    data class RemovedFromChannel(val channelId: String) : Push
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
    val deleteAccount = Operation("deleteAccount", Empty.serializer(), Empty.serializer())
    val report = Operation("report", ReportRequest.serializer(), Empty.serializer())
    val setUsername = Operation("setUsername", SetUsernameRequest.serializer(), SetUsernameReply.serializer())
    val sendMessage = Operation("sendMessage", SendMessageRequest.serializer(), SendMessageReply.serializer())
    val listChannels = Operation("listChannels", ListChannelsRequest.serializer(), ListChannelsReply.serializer())
    val createChannel = Operation("createChannel", CreateChannelRequest.serializer(), ChannelReply.serializer())
    val joinChannel = Operation("joinChannel", ChannelRequest.serializer(), ChannelReply.serializer())
    val leaveChannel = Operation("leaveChannel", ChannelRequest.serializer(), Empty.serializer())
    val deleteChannel = Operation("deleteChannel", ChannelRequest.serializer(), Empty.serializer())
    val channelMembers = Operation("channelMembers", ChannelRequest.serializer(), ChannelMembersReply.serializer())
    val setChannelNotifications =
        Operation("setChannelNotifications", SetChannelNotificationsRequest.serializer(), Empty.serializer())
    val muteMember = Operation("muteMember", MemberRequest.serializer(), MuteReply.serializer())
    val unmuteMember = Operation("unmuteMember", MemberRequest.serializer(), Empty.serializer())
    val voteMute = Operation("voteMute", MemberRequest.serializer(), Empty.serializer())
    val removeMember = Operation("removeMember", MemberRequest.serializer(), Empty.serializer())
    val channelHistory =
        Operation("channelHistory", ChannelHistoryRequest.serializer(), ChannelHistoryReply.serializer())
}

/** The default channel of a zone: `<zoneId>.0` (wire-format.md "Channels"). */
fun defaultChannelId(zoneId: String): String = "$zoneId.0"

/** The zone of a default channel id, or null if [channelId] isn't one. */
fun zoneOfDefaultChannel(channelId: String): String? = channelId.removeSuffix(".0").takeIf { it != channelId }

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
    OUT_OF_ZONE,
    CHANNEL_NOT_FOUND,
    CHANNEL_NAME_INVALID,
    CHANNEL_NAME_TAKEN,
    CHANNEL_LIMIT_REACHED,
    ZONE_FULL,
    NOT_CREATOR,
    CANNOT_LEAVE_DEFAULT,
    CANNOT_DELETE_DEFAULT,
    MUTED,
    CUSTOM_CHANNEL_ONLY,
    DEFAULT_CHANNEL_ONLY,
    USER_NOT_IN_CHANNEL,
    USER_NOT_IN_ZONE,
    CANNOT_TARGET_SELF,
    REMOVED_FROM_CHANNEL,
    REPLY_NOT_FOUND,
    USER_NOT_FOUND,
    REPORT_LIMIT_REACHED,
    RATE_LIMITED,
    INTERNAL,
    UNKNOWN;

    companion object {
        fun fromWire(code: String?): ErrorCode = entries.firstOrNull { it.name == code } ?: UNKNOWN
    }
}

/** Why a [V2Client.call] didn't succeed. */
sealed interface V2Error {
    /** The server answered with an `error` reply. [mutedUntil]: from `details` of a MUTED error. */
    data class Server(val code: ErrorCode, val message: String?, val mutedUntil: Long? = null) : V2Error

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
