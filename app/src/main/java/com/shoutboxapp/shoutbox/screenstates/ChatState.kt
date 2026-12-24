package com.shoutboxapp.shoutbox.screenstates

import com.shoutboxapp.shoutbox.data.ChannelAccess

/** One message as the chat screen shows it. */
data class ChatMessage(
    val messageId: String,
    val username: String,
    val text: String,
    /** Server time, epoch milliseconds. */
    val timestamp: Long,
    /** Sent by the logged-in user. */
    val isMine: Boolean,
)

data class ChatState(
    val chatHistory: List<ChatMessage> = emptyList(),
    /** The connection is open and logged in, so messages can be sent. */
    val isConnected: Boolean = false,
    /** Waiting for the server to accept the message being sent. */
    val sending: Boolean = false,
    /** A default channel is shown as its zone ([name] = the zone's name, null → "Nearby"). */
    val isDefaultChannel: Boolean = true,
    /** The custom channel's name, or the zone's name for a default channel. */
    val name: String? = null,
    /** null while unknown. */
    val memberCount: Int? = null,
    /** Whether the user can send here; if not, the screen says why. */
    val access: ChannelAccess = ChannelAccess.UNKNOWN_ZONE,
)
