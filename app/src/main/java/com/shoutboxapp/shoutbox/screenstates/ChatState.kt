package com.shoutboxapp.shoutbox.screenstates

import androidx.annotation.StringRes
import com.shoutboxapp.shoutbox.data.ChannelAccess
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelMember

/** One message as the chat screen shows it. */
data class ChatMessage(
    val messageId: String,
    val senderId: String,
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
    /** A member (always true for the default channel). */
    val joined: Boolean = false,
    val isCreator: Boolean = false,
    /** This user's notification switch for the channel. */
    val notifications: Boolean = false,
    /** A join, leave, delete or notification change is in progress. */
    val acting: Boolean = false,
) {
    /** Channel actions (menu, join) only work in the current zone, on a channel that still exists. */
    val canAct: Boolean get() = isConnected && (access == ChannelAccess.CAN_SEND || access == ChannelAccess.NOT_JOINED)
}

/** The members dialog. */
data class MembersState(
    val loading: Boolean = false,
    val count: Int = 0,
    /** In the order they joined; null for the default channel (only the count is shared). */
    val members: List<ChannelMember>? = null,
    val myUserId: String? = null,
    @StringRes val error: Int? = null,
)
