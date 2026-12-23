package com.shoutboxapp.shoutbox.screenstates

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
)
