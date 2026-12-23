package com.shoutboxapp.shoutbox.data

import android.util.Log
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.data.local.MessageDao
import com.shoutboxapp.shoutbox.data.local.MessageEntity
import com.shoutboxapp.shoutbox.data.remote.v2.MessagePush
import com.shoutboxapp.shoutbox.data.remote.v2.NEARBY_CHANNEL_ID
import com.shoutboxapp.shoutbox.data.remote.v2.Operations
import com.shoutboxapp.shoutbox.data.remote.v2.Push
import com.shoutboxapp.shoutbox.data.remote.v2.SendMessageReply
import com.shoutboxapp.shoutbox.data.remote.v2.SendMessageRequest
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "ChatRepository"

/** How many messages the chat shows, and how many the phone keeps. */
private const val SHOWN = 100
private const val KEPT = 1000

/** wire-format.md, sendMessage: 1–1000 characters after trimming. */
const val MAX_MESSAGE_LENGTH = 1000

/**
 * Chat messages (protocol v2): sending them, receiving them and storing them.
 *
 * Every message is saved to Room under its server `messageId`, and [messages] reads Room, so Room is
 * the single source of truth. A message that arrives more than once (our own copy after
 * `sendMessage.ok`, the same message by WebSocket and FCM) is stored once.
 *
 * Until zones and channels exist (M4) everything is in the "nearby" channel.
 */
class ChatRepository(
    private val client: V2Client,
    private val session: SessionManager,
    private val dao: MessageDao,
    scope: CoroutineScope,
    private val log: (String) -> Unit = { Log.w(TAG, it) },
) {
    /** The newest messages of the nearby channel, oldest first. */
    val messages: Flow<List<ChatMessage>> =
        combine(dao.latest(NEARBY_CHANNEL_ID, SHOWN), session.state) { rows, state ->
            val myId = (state as? SessionState.SignedIn)?.userId
            rows.asReversed().map { it.toChatMessage(myId) }
        }

    init {
        scope.launch {
            client.pushes.collect { push ->
                when (push) {
                    is Push.Message -> save(push.message.toEntity())
                }
            }
        }
        // Messages belong to whoever was logged in; the next person on this phone starts empty.
        scope.launch {
            session.state.collect { if (it == SessionState.SignedOut) dao.deleteAll() }
        }
    }

    /**
     * Sends [text] to the nearby channel. On success the message is saved with the server's id and
     * time, so it shows up in order right away.
     */
    suspend fun send(text: String): V2Result<SendMessageReply> {
        val me = session.state.value as? SessionState.SignedIn
        if (me == null || !session.isReady.value) return V2Result.Failed(V2Error.NotConnected)
        val trimmed = text.trim()
        val result = client.call(Operations.sendMessage, SendMessageRequest(NEARBY_CHANNEL_ID, trimmed, replyOf = null))
        if (result is V2Result.Ok) {
            save(
                MessageEntity(
                    messageId = result.value.messageId,
                    channelId = NEARBY_CHANNEL_ID,
                    senderId = me.userId,
                    senderUsername = me.username.orEmpty(),
                    text = trimmed,
                    replyOf = null,
                    timestamp = result.value.timestamp,
                ),
            )
        }
        return result
    }

    /** A message that came by FCM (see [messageFromFcmData]). Ignored if nobody is logged in. */
    suspend fun saveFromFcm(data: Map<String, String>) {
        // The app may have just been started for this push, so wait until the saved session is read.
        val state = session.state.first { it != SessionState.Loading }
        if (state !is SessionState.SignedIn) {
            log("Ignoring an FCM message while logged out")
            return
        }
        val message = messageFromFcmData(data)
        if (message == null) {
            log("Ignoring FCM data without a message")
            return
        }
        save(message)
    }

    private suspend fun save(message: MessageEntity) {
        dao.insert(message)
        dao.deleteAllButNewest(KEPT)
    }
}

fun MessagePush.toEntity() = MessageEntity(
    messageId = messageId,
    channelId = channelId,
    senderId = senderId,
    senderUsername = senderUsername,
    text = text,
    replyOf = replyOf,
    timestamp = timestamp,
)

/**
 * Reads the data part of an FCM push (wire-format.md: the `message` fields as strings, `type` =
 * "message", `replyOf` only when set). null if it isn't a complete message.
 */
fun messageFromFcmData(data: Map<String, String>): MessageEntity? {
    if (data["type"] != "message") return null
    return MessageEntity(
        messageId = data["messageId"] ?: return null,
        channelId = data["channelId"] ?: return null,
        senderId = data["senderId"] ?: return null,
        senderUsername = data["senderUsername"] ?: return null,
        text = data["text"] ?: return null,
        replyOf = data["replyOf"]?.takeIf { it.isNotEmpty() },
        timestamp = data["timestamp"]?.toLongOrNull() ?: return null,
    )
}

private fun MessageEntity.toChatMessage(myUserId: String?) = ChatMessage(
    messageId = messageId,
    username = senderUsername,
    text = text,
    timestamp = timestamp,
    isMine = senderId == myUserId,
)
