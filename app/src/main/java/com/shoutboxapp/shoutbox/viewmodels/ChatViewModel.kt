package com.shoutboxapp.shoutbox.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.ChannelAccess
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.MAX_MESSAGE_LENGTH
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.channelAccess
import com.shoutboxapp.shoutbox.data.remote.v2.ChannelInfo
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import com.shoutboxapp.shoutbox.data.remote.v2.zoneOfDefaultChannel
import com.shoutboxapp.shoutbox.screenstates.ChatState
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
 * State and actions for one channel's chat. Which channel comes from the navigation route
 * ([CHANNEL_ID]). The connection and login are looked after by [SessionViewModel].
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val chat: ChatRepository,
    channels: ChannelRepository,
    session: SessionManager,
) : ViewModel() {

    val channelId: String = checkNotNull(savedState[CHANNEL_ID]) { "No channelId in the route" }

    private val sending = MutableStateFlow(false)

    /** For a default channel, its zone (for the name); none for a custom channel. */
    private val defaultZone = zoneOfDefaultChannel(channelId)?.let(channels::zone) ?: flowOf(null)

    private val channelInfo = combine(channels.channel(channelId), defaultZone, session.zone) { channel, zone, current ->
        val isDefault = zoneOfDefaultChannel(channelId) != null
        Header(
            isDefault = isDefault,
            // The current zone's name comes with the login, before the zones table has it.
            name = if (isDefault) zone?.name ?: current?.zoneName?.takeIf { current.defaultChannelId == channelId }
            else channel?.name,
            memberCount = channel?.memberCount?.takeIf { channel.kind == ChannelInfo.KIND_CUSTOM || it > 0 },
            access = channelAccess(channelId, channel, current),
        )
    }

    val state: StateFlow<ChatState> = combine(
        chat.messages(channelId), session.isReady, sending, channelInfo,
    ) { messages, ready, isSending, header ->
        ChatState(
            chatHistory = messages,
            isConnected = ready,
            sending = isSending,
            isDefaultChannel = header.isDefault,
            name = header.name,
            memberCount = header.memberCount,
            access = header.access,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatState())

    private val _draft = MutableStateFlow("")
    /** What's typed in the message box; kept if sending fails so nothing is lost. */
    val draft: StateFlow<String> = _draft.asStateFlow()

    private val _error = MutableStateFlow<Int?>(null)
    /** A one-off message for the UI to show as a toast, then clear with [clearError]. */
    val error: StateFlow<Int?> = _error.asStateFlow()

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

    fun clearError() {
        _error.value = null
    }

    private fun showError(@StringRes message: Int) {
        _error.value = message
    }

    private data class Header(val isDefault: Boolean, val name: String?, val memberCount: Int?, val access: ChannelAccess)

    companion object {
        /** The navigation argument with the channel's id (see Routes.channel). */
        const val CHANNEL_ID = "channelId"
    }
}
