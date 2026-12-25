package com.shoutboxapp.shoutbox.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.BlockRepository
import com.shoutboxapp.shoutbox.data.ReportRepository
import com.shoutboxapp.shoutbox.data.ChannelAccess
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.MAX_MESSAGE_LENGTH
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.data.channelAccess
import com.shoutboxapp.shoutbox.data.local.MessageEntity
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.ErrorCode
import com.shoutboxapp.shoutbox.data.remote.v2.ReportReason
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import com.shoutboxapp.shoutbox.data.remote.v2.zoneOfDefaultChannel
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import com.shoutboxapp.shoutbox.screenstates.ChatState
import com.shoutboxapp.shoutbox.screenstates.MembersState
import dagger.hilt.android.lifecycle.HiltViewModel
import com.shoutboxapp.shoutbox.R
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State and actions for one channel's chat: messages, and join / leave / delete / members / notifications, and
 * moderation (mute, unmute, remove for a custom channel's creator; a vote to mute in the default channel).
 * Which channel comes from the navigation route ([CHANNEL_ID]). The connection and login are looked after by
 * [SessionViewModel].
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val chat: ChatRepository,
    private val channels: ChannelRepository,
    private val session: SessionManager,
    private val blocks: BlockRepository,
    private val reports: ReportRepository,
) : ViewModel() {

    val channelId: String = checkNotNull(savedState[CHANNEL_ID]) { "No channelId in the route" }

    /** The name from a notification, shown until the channel is stored. */
    private val nameFromRoute: String? = savedState[CHANNEL_NAME]

    private val isDefault = zoneOfDefaultChannel(channelId) != null

    private val sending = MutableStateFlow(false)

    /** A join, leave, delete or notification change in progress. */
    private val acting = MutableStateFlow(false)

    /** For a default channel, its zone (for the name); none for a custom channel. */
    private val defaultZone = zoneOfDefaultChannel(channelId)?.let(channels::zone) ?: flowOf(null)

    /**
     * When my mute here ends, or null; turns null by itself when that time comes, so the message box comes back
     * without a push (the server sends none when a mute ends).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val mutedUntil: Flow<Long?> = channels.channel(channelId)
        .map { it?.mutedUntil }
        .distinctUntilChanged()
        .flatMapLatest { until ->
            flow {
                val left = (until ?: 0) - System.currentTimeMillis()
                if (until != null && left > 0) {
                    emit(until)
                    delay(left)
                }
                emit(null)
            }
        }

    private val header = combine(
        channels.channel(channelId), defaultZone, session.zone, channels.listedZone, mutedUntil,
    ) { channel, zone, current, listed, muted ->
        ChatState(
            isDefaultChannel = isDefault,
            // The current zone's name comes with the login, before the zones table has it.
            name = if (isDefault) zone?.name ?: current?.zoneName?.takeIf { current.defaultChannelId == channelId }
            else channel?.name ?: nameFromRoute,
            memberCount = channel?.memberCount?.takeIf { channel.kind == ChannelInfo.KIND_CUSTOM || it > 0 },
            access = channelAccess(channelId, channel, current, listLoaded = listed == current?.zoneId),
            joined = isDefault || channel?.joined == true,
            isCreator = channel?.isCreator == true,
            // The default channel's switch starts on (wire-format: one switch per user, default on).
            notifications = channel?.notifications ?: isDefault,
            mutedUntil = muted,
        )
    }

    init {
        // Missed messages: whenever the channel can be read (opened, reconnected, just joined), ask the server for
        // the ones newer than what's stored. Old zones and removed channels can't be read on the server.
        viewModelScope.launch {
            combine(session.isReady, header) { ready, h -> ready && h.access == ChannelAccess.CAN_SEND }
                .distinctUntilChanged()
                .collect { canRead -> if (canRead) chat.loadHistory(channelId) }
        }
    }

    val state: StateFlow<ChatState> = combine(
        chat.messages(channelId), session.isReady, sending, acting, header,
    ) { messages, ready, isSending, isActing, h ->
        h.copy(chatHistory = messages, isConnected = ready, sending = isSending, acting = isActing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatState())

    private val _draft = MutableStateFlow("")
    /** What's typed in the message box; kept if sending fails so nothing is lost. */
    val draft: StateFlow<String> = _draft.asStateFlow()

    private val _replyingTo = MutableStateFlow<ChatMessage?>(null)
    /** The message the next one replies to (shown above the message box), or null. */
    val replyingTo: StateFlow<ChatMessage?> = _replyingTo.asStateFlow()

    fun startReply(message: ChatMessage) {
        if (message.event == null) _replyingTo.value = message
    }

    fun cancelReply() {
        _replyingTo.value = null
    }

    private val _error = MutableStateFlow<Int?>(null)
    /** A one-off message (an error, or "vote counted") for the UI to show as a toast, then clear with [clearError]. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    private val _members = MutableStateFlow<MembersState?>(null)
    /** The members dialog, or null when it's closed. */
    val members: StateFlow<MembersState?> = _members.asStateFlow()

    /** Users I blocked: marked in the members list (their messages are already left out of [state]). */
    val blockedIds: StateFlow<Set<String>> =
        blocks.blockedIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _closed = MutableStateFlow(false)
    /** True once the channel was deleted from here: the screen goes back to the list. */
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    fun onDraftChange(text: String) {
        // One line, at most the server's limit.
        _draft.value = text.replace("\n", " ").take(MAX_MESSAGE_LENGTH)
    }

    fun send() {
        val text = _draft.value
        if (text.isBlank() || sending.value || state.value.access != ChannelAccess.CAN_SEND) return
        sending.value = true
        viewModelScope.launch {
            val replyTo = _replyingTo.value
            when (val result = chat.send(channelId, text, replyTo)) {
                is V2Result.Ok -> {
                    _draft.update { if (it == text) "" else it }
                    _replyingTo.update { if (it == replyTo) null else it }
                }
                is V2Result.Failed -> {
                    val error = result.error
                    // The original is too old (the server keeps 24 hours): the text stays, to send as a plain message.
                    if (error is V2Error.Server && error.code == ErrorCode.REPLY_NOT_FOUND) _replyingTo.value = null
                    // Muted meanwhile (a push missed while away): the box turns into "muted until …".
                    if (error is V2Error.Server && error.code == ErrorCode.MUTED && error.mutedUntil != null) {
                        channels.noteMuted(channelId, error.mutedUntil)
                    }
                    showError(error.messageRes())
                }
            }
            sending.value = false
        }
    }

    fun join() = act({ channels.join(channelId) })

    fun leave() = act({ channels.leave(channelId) })

    fun delete() = act({ channels.delete(channelId) }) { _closed.value = true }

    fun setNotifications(on: Boolean) = act({ channels.setNotifications(channelId, on) })

    fun showMembers() {
        _members.value = MembersState(loading = true)
        loadMembers()
    }

    /** Fills the open members dialog (again, after a change made from it). */
    private fun loadMembers() {
        viewModelScope.launch {
            val me = (session.state.value as? SessionState.SignedIn)?.userId
            val result = channels.members(channelId)
            if (_members.value == null) return@launch // closed meanwhile
            _members.value = when (result) {
                is V2Result.Ok -> MembersState(
                    count = result.value.memberCount,
                    members = result.value.members,
                    myUserId = me,
                    canModerate = state.value.canModerate,
                    loadedAt = System.currentTimeMillis(),
                )
                is V2Result.Failed -> MembersState(error = result.error.messageRes())
            }
        }
    }

    /**
     * Creator: mutes [userId] here for 30 minutes. Everyone else is told by the server; the creator isn't, so the
     * line in the chat is added here.
     */
    fun mute(userId: String, username: String) = act({ channels.mute(channelId, userId) }) {
        chat.saveEvent(channelId, userId, username, MessageEntity.EVENT_MUTED, it.mutedUntil)
        if (_members.value != null) loadMembers()
    }

    fun unmute(userId: String, username: String) = act({ channels.unmute(channelId, userId) }) {
        chat.saveEvent(channelId, userId, username, MessageEntity.EVENT_UNMUTED)
        if (_members.value != null) loadMembers()
    }

    /** Creator: removes [userId] from the channel; they can't join again while it exists. */
    fun removeMember(userId: String, username: String) = act({ channels.removeMember(channelId, userId) }) {
        chat.saveEvent(channelId, userId, username, MessageEntity.EVENT_REMOVED)
        if (_members.value != null) loadMembers()
    }

    /** Default channel: one vote to mute [userId]. Only "counted" is shown; the count stays secret. */
    fun voteMute(userId: String) = act({ channels.voteMute(channelId, userId) }) {
        showError(R.string.vote_counted)
    }

    /**
     * Reports [userId] (for [messageId], or null: as a user) to the operator; [alsoBlock] blocks them afterwards.
     * Works in any channel, also read-only ones: only the connection is needed.
     */
    fun report(
        userId: String,
        username: String,
        messageId: String?,
        reason: ReportReason,
        details: String,
        alsoBlock: Boolean,
    ) = act({ reports.report(userId, messageId, reason, details) }) {
        if (alsoBlock) blocks.block(userId, username)
        showError(if (alsoBlock) R.string.report_sent_blocked else R.string.report_sent)
    }

    /** Personal block (app-only): hides [username]'s messages from me everywhere. */
    fun block(userId: String, username: String) {
        viewModelScope.launch { blocks.block(userId, username) }
    }

    fun unblock(userId: String) {
        viewModelScope.launch { blocks.unblock(userId) }
    }

    fun hideMembers() {
        _members.value = null
    }

    fun clearError() {
        _error.value = null
    }

    /** Runs one channel action at a time; a failure is shown as a toast, a success goes to [onOk]. */
    private fun <T> act(action: suspend () -> V2Result<T>, onOk: suspend (T) -> Unit = {}) {
        if (acting.value) return
        acting.value = true
        viewModelScope.launch {
            when (val result = action()) {
                is V2Result.Ok -> onOk(result.value)
                is V2Result.Failed -> showError(result.error.messageRes())
            }
            acting.value = false
        }
    }

    private fun showError(@StringRes message: Int) {
        _error.value = message
    }

    companion object {
        /** The navigation argument with the channel's id (see Routes.channel). */
        const val CHANNEL_ID = "channelId"

        /** Optional navigation argument: the channel's name, from a notification. */
        const val CHANNEL_NAME = "channelName"
    }
}
