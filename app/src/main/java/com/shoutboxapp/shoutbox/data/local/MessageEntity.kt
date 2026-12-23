package com.shoutboxapp.shoutbox.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One chat message (protocol v2). [messageId] is the server's id, so the same message arriving
 * twice (WebSocket push, FCM, our own sendMessage reply) is stored once.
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
    /** Server time, epoch milliseconds. */
    val timestamp: Long,
)
