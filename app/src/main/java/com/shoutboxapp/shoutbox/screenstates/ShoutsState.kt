package com.shoutboxapp.shoutbox.screenstates

// Define the custom data structure for chat history items
data class ChatMessage(
    val user: String,      // The user who sent the message
    val message: String,   // The content of the message
    val distance: Double,   // Distance from which messgae has come
    val timestamp: Long     // Timestamp of the message (optional)
)

data class ShoutsState(
    val chatHistory: List<ChatMessage> = emptyList(),
    val isConnected: Boolean = false,
    val nearbyUsersNum: Int = 0,
    val username: String = "",
)
