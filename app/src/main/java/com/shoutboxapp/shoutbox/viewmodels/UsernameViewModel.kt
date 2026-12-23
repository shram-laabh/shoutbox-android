package com.shoutboxapp.shoutbox.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.R
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.USERNAME_MAX_LENGTH
import com.shoutboxapp.shoutbox.data.auth.isValidUsername
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.messageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UsernameUiState(
    val username: String = "",
    /** Showing "this can't be changed later, use it?" */
    val confirming: Boolean = false,
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val isValid: Boolean get() = isValidUsername(username)
}

/**
 * Choosing the username once, after the first login (`setUsername`). When it's accepted the
 * session gets the username and MainActivity moves on to the chat.
 */
@HiltViewModel
class UsernameViewModel @Inject constructor(
    private val session: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(UsernameUiState())
    val state: StateFlow<UsernameUiState> = _state.asStateFlow()

    /** Whether the connection is logged in; the button waits for it. */
    val isConnected: StateFlow<Boolean> = session.isReady

    fun onUsernameChange(input: String) {
        _state.update { it.copy(username = input.trim().take(USERNAME_MAX_LENGTH), error = null) }
    }

    /** First press: check the rules, then ask for confirmation. */
    fun submit() {
        val current = _state.value
        if (current.busy) return
        if (!current.isValid) {
            _state.update { it.copy(error = R.string.error_username_invalid) }
            return
        }
        _state.update { it.copy(confirming = true) }
    }

    fun cancelConfirm() {
        _state.update { it.copy(confirming = false) }
    }

    fun confirm() {
        _state.update { it.copy(confirming = false, busy = true, error = null) }
        viewModelScope.launch {
            when (val result = session.setUsername(_state.value.username)) {
                is V2Result.Ok -> Unit // MainActivity moves on when the session has the username
                is V2Result.Failed -> _state.update { it.copy(busy = false, error = result.error.messageRes()) }
            }
        }
    }
}
