package com.shoutboxapp.shoutbox.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.MAX_MESSAGE_LENGTH
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import com.shoutboxapp.shoutbox.screenstates.ChatState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State and actions for the chat screen. The connection and login are looked after by
 * [SessionViewModel]; this one only reads and sends messages.
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chat: ChatRepository,
    session: SessionManager,
) : ViewModel() {

    private val sending = MutableStateFlow(false)

    val state: StateFlow<ChatState> = combine(chat.messages, session.isReady, sending) { messages, ready, isSending ->
        ChatState(chatHistory = messages, isConnected = ready, sending = isSending)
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
        if (text.isBlank() || sending.value) return
        sending.value = true
        viewModelScope.launch {
            when (val result = chat.send(text)) {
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
}
