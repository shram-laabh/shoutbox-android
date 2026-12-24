package com.shoutboxapp.shoutbox.data

import android.util.Log
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.data.local.MessageDao
import com.shoutboxapp.shoutbox.data.local.MessageEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelHistoryReply
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelHistoryRequest
import com.shoutboxapp.shoutbox.data.remote.v2.MemberMutedPush
import com.shoutboxapp.shoutbox.data.remote.v2.MemberPush
import com.shoutboxapp.shoutbox.data.remote.v2.MessagePush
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
import java.util.UUID

private const val TAG = "ChatRepository"

/** How many messages a chat shows, and how many the phone keeps (all zones and channels together, open-questions #6). */
private const val SHOWN = 100
private const val KEPT = 10_000

/** wire-format.md, sendMessage: 1–1000 characters after trimming. */
const val MAX_MESSAGE_LENGTH = 1000

/**
 * Chat messages (protocol v2): sending them, receiving them and storing them.
 *
 * Every message is saved to Room under its server `messageId`, and [messages] reads Room, so Room is
 * the single source of truth. A message that arrives more than once (our own copy after
 * `sendMessage.ok`, the same message by WebSocket and FCM) is stored once. Past [KEPT] messages, the
 * oldest are deleted.
 *
 * Messages missed while the app was closed (or before joining) come from the server's history ([loadHistory]): it
 * keeps 24 hours, at most 200 per channel (wire-format.md "History").
 *
 * Moderation pushes become lines in the chat ([MessageEntity.event]): someone muted, unmuted or removed.
 */
class ChatRepository(
    private val client: V2Client,
    private val session: SessionManager,
    private val dao: MessageDao,
    scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.w(TAG, it) },
) {
    /** The newest messages of [channelId], oldest first. */
    fun messages(channelId: String): Flow<List<ChatMessage>> =
        combine(dao.latest(channelId, SHOWN), session.state) { rows, state ->
            val myId = (state as? SessionState.SignedIn)?.userId
            rows.asReversed().map { it.toChatMessage(myId) }
        }

    init {
        scope.launch {
            client.pushes.collect { push ->
                when (push) {
                    is Push.Message -> save(push.message.toEntity())
                    is Push.MemberMuted -> push.muted.let {
                        val event = if (it.by == MemberMutedPush.BY_VOTE) MessageEntity.EVENT_VOTE_MUTED else MessageEntity.EVENT_MUTED
                        saveEvent(it.channelId, it.userId, it.username, event, it.mutedUntil)
                    }
                    is Push.MemberUnmuted -> push.unmuted.let {
                        saveEvent(it.channelId, it.userId, it.username, MessageEntity.EVENT_UNMUTED)
                    }
                    is Push.MemberLeft -> push.member.takeIf { it.reason == MemberPush.REASON_REMOVED }?.let {
                        saveEvent(it.channelId, it.userId, it.username, MessageEntity.EVENT_REMOVED)
                    }
                    is Push.RemovedFromChannel -> (session.state.value as? SessionState.SignedIn)?.let {
                        saveEvent(push.channelId, it.userId, it.username.orEmpty(), MessageEntity.EVENT_REMOVED)
                    }
                    else -> Unit
                }
            }
        }
        // Messages belong to whoever was logged in; the next person on this phone starts empty.
        scope.launch {
            session.state.collect { if (it == SessionState.SignedOut) dao.deleteAll() }
        }
    }

    /**
     * Sends [text] to [channelId], as a reply to [replyTo] if given. On success the message is saved with the
     * server's id and time, so it shows up in order right away, with the same quote the server makes ([quoteOf]).
     */
    suspend fun send(channelId: String, text: String, replyTo: ChatMessage? = null): V2Result<SendMessageReply> {
        val me = session.state.value as? SessionState.SignedIn
        if (me == null || !session.isReady.value) return V2Result.Failed(V2Error.NotConnected)
        val trimmed = text.trim()
        val result = client.call(Operations.sendMessage, SendMessageRequest(channelId, trimmed, replyOf = replyTo?.messageId))
        if (result is V2Result.Ok) {
            save(
                MessageEntity(
                    messageId = result.value.messageId,
                    channelId = channelId,
                    senderId = me.userId,
                    senderUsername = me.username.orEmpty(),
                    text = trimmed,
                    replyOf = replyTo?.messageId,
                    timestamp = result.value.timestamp,
                    replyToSenderId = replyTo?.senderId,
                    replyToSenderUsername = replyTo?.username,
                    replyToText = replyTo?.let { quoteOf(it.text) },
                ),
            )
        }
        return result
    }

    /**
     * Asks the server for [channelId]'s messages newer than the newest one stored here (all it keeps, if none) and
     * stores them; those already here are skipped by messageId.
     */
    suspend fun loadHistory(channelId: String): V2Result<ChannelHistoryReply> {
        if (session.state.value !is SessionState.SignedIn || !session.isReady.value) {
            return V2Result.Failed(V2Error.NotConnected)
        }
        val after = dao.newestMessageId(channelId)
        val result = client.call(Operations.channelHistory, ChannelHistoryRequest(channelId, after))
        when (result) {
            is V2Result.Ok -> {
                result.value.messages.forEach { dao.insert(it.toEntity()) }
                dao.deleteAllButNewest(KEPT)
            }
            is V2Result.Failed -> log("channelHistory $channelId failed: ${result.error}")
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

    /**
     * A line in [channelId]'s chat about [username] ([MessageEntity.event]), at the phone's time. The pushes make
     * these; the creator, who gets no push for their own action, records it with this.
     */
    suspend fun saveEvent(channelId: String, userId: String, username: String, event: String, until: Long? = null) =
        save(
            MessageEntity(
                messageId = "event-${UUID.randomUUID()}",
                channelId = channelId,
                senderId = userId,
                senderUsername = username,
                text = "",
                replyOf = null,
                timestamp = clock(),
                event = event,
                eventUntil = until,
            ),
        )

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
    replyOf = replyOf ?: replyTo?.messageId,
    timestamp = timestamp,
    replyToSenderId = replyTo?.senderId,
    replyToSenderUsername = replyTo?.senderUsername,
    replyToText = replyTo?.text,
)

/** wire-format.md `replyTo.text`: the first [REPLY_QUOTE_LENGTH] characters, "…" added if longer (as the server does). */
fun quoteOf(text: String): String {
    if (text.codePointCount(0, text.length) <= REPLY_QUOTE_LENGTH) return text
    return text.substring(0, text.offsetByCodePoints(0, REPLY_QUOTE_LENGTH)) + "…"
}

private const val REPLY_QUOTE_LENGTH = 100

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
        replyToSenderId = data["replyToSenderId"],
        replyToSenderUsername = data["replyToSenderUsername"],
        replyToText = data["replyToText"],
    )
}

private fun MessageEntity.toChatMessage(myUserId: String?) = ChatMessage(
    messageId = messageId,
    senderId = senderId,
    username = senderUsername,
    text = text,
    timestamp = timestamp,
    isMine = senderId == myUserId,
    event = event,
    eventUntil = eventUntil,
    replyOf = replyOf,
    replyToSenderId = replyToSenderId,
    replyToUsername = replyToSenderUsername,
    replyToText = replyToText,
)
