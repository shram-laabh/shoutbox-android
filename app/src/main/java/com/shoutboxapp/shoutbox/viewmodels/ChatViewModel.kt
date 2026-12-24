package com.shoutboxapp.shoutbox.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.BlockRepository
import com.shoutboxapp.shoutbox.data.ChannelAccess
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.MAX_MESSAGE_LENGTH
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.data.channelAccess
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import com.shoutboxapp.shoutbox.data.remote.v2.zoneOfDefaultChannel
import com.shoutboxapp.shoutbox.screenstates.ChatState
import com.shoutboxapp.shoutbox.screenstates.MembersState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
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
 * State and actions for one channel's chat: messages, and join / leave / delete / members / notifications.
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

    private val header = combine(
        channels.channel(channelId), defaultZone, session.zone, channels.listedZone,
    ) { channel, zone, current, listed ->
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
        )
    }

    val state: StateFlow<ChatState> = combine(
        chat.messages(channelId), session.isReady, sending, acting, header,
    ) { messages, ready, isSending, isActing, h ->
        h.copy(chatHistory = messages, isConnected = ready, sending = isSending, acting = isActing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatState())

    private val _draft = MutableStateFlow("")
    /** What's typed in the message box; kept if sending fails so nothing is lost. */
    val draft: StateFlow<String> = _draft.asStateFlow()

    private val _error = MutableStateFlow<Int?>(null)
    /** A one-off message for the UI to show as a toast, then clear with [clearError]. */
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
            when (val result = chat.send(channelId, text)) {
                is V2Result.Ok -> _draft.update { if (it == text) "" else it }
                is V2Result.Failed -> showError(result.error.messageRes())
            }
            sending.value = false
        }
    }

    fun join() = act { channels.join(channelId) }

    fun leave() = act { channels.leave(channelId) }

    fun delete() = act { channels.delete(channelId).also { if (it is V2Result.Ok) _closed.value = true } }

    fun setNotifications(on: Boolean) = act { channels.setNotifications(channelId, on) }

    fun showMembers() {
        _members.value = MembersState(loading = true)
        viewModelScope.launch {
            val me = (session.state.value as? SessionState.SignedIn)?.userId
            _members.value = when (val result = channels.members(channelId)) {
                is V2Result.Ok -> MembersState(
                    count = result.value.memberCount,
                    members = result.value.members,
                    myUserId = me,
                )
                is V2Result.Failed -> MembersState(error = result.error.messageRes())
            }
        }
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

    /** Runs one channel action at a time; a failure is shown as a toast. */
    private fun act(action: suspend () -> V2Result<*>) {
        if (acting.value) return
        acting.value = true
        viewModelScope.launch {
            val result = action()
            if (result is V2Result.Failed) showError(result.error.messageRes())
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
