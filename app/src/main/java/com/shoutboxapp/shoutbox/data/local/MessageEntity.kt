package com.shoutboxapp.shoutbox.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One chat message (protocol v2). [messageId] is the server's id, so the same message arriving
 * twice (WebSocket push, FCM, our own sendMessage reply) is stored once.
 *
 * A row with an [event] is no message but a line about the channel ("ravi was muted"): made by the app from a
 * moderation push, with a local id ("event-…"), the phone's time, and the user it is about as sender, so blocking
 * someone hides those lines too.
 */
@Entity(tableName = "messages", indices = [Index("channelId", "timestamp")])
data class MessageEntity(
    @PrimaryKey val messageId: String,
    val channelId: String,
    val senderId: String,
    val senderUsername: String,
    val text: String,
    /** messageId of the message this replies to, or null. */
    val replyOf: String?,
    /** Server time, epoch milliseconds (an [event]'s: phone time). */
    val timestamp: Long,
    /** null for a message; else one of the EVENT_ values. */
    val event: String? = null,
    /** The mute's end, for [EVENT_MUTED] and [EVENT_VOTE_MUTED]. */
    val eventUntil: Long? = null,
    /** For a reply, the quote of the original (wire-format.md `replyTo`): its sender and first 100 characters. */
    val replyToSenderId: String? = null,
    val replyToSenderUsername: String? = null,
    val replyToText: String? = null,
) {
    companion object {
        /** The creator muted the user. */
        const val EVENT_MUTED = "muted"

        /** People in the area voted to mute the user. */
        const val EVENT_VOTE_MUTED = "voteMuted"
        const val EVENT_UNMUTED = "unmuted"

        /** The creator removed the user from the channel. */
        const val EVENT_REMOVED = "removed"
    }
}
