package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.SendResult
import com.shoutboxapp.shoutbox.data.ShoutRepository
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.screenstates.ShoutsState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State and actions for the chat screen. `@HiltViewModel` lets Hilt create it, and it survives
 * screen rotation, so the connection isn't reopened when the phone turns.
 */
@HiltViewModel
class ShoutsViewModel @Inject constructor(
    private val shoutRepository: ShoutRepository,
    session: SessionManager,
) : ViewModel() {

    val state: StateFlow<ShoutsState> = combine(
        shoutRepository.messages,
        shoutRepository.isConnected,
        shoutRepository.nearbyUsers,
        session.state,
    ) { messages, connected, nearby, sessionState ->
        // Until M3c moves the chat to v2, v1 shouts go out under the v2 username.
        val username = (sessionState as? SessionState.SignedIn)?.username.orEmpty()
        ShoutsState(chatHistory = messages, isConnected = connected, nearbyUsersNum = nearby, username = username)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShoutsState())

    private val _errorMessage = MutableStateFlow<String?>(null)
    /** A one-off message for the UI to show as a toast, then clear with [clearError]. */
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    init {
        shoutRepository.connect()
        shoutRepository.ensureFcmToken()
        refreshLocation()
    }

    fun sendShout(text: String) {
        when (shoutRepository.sendShout(state.value.username, text)) {
            SendResult.SENT -> Unit
            SendResult.NO_LOCATION -> {
                _errorMessage.value = "Location is needed to shout. Allow location access in Settings."
                refreshLocation()
            }
            SendResult.NOT_CONNECTED -> {
                _errorMessage.value = "Not connected. Retrying…"
                shoutRepository.reconnectNow()
            }
            SendResult.NOT_REGISTERED -> {
                _errorMessage.value = "Still setting up the connection. Try again in a moment."
                shoutRepository.ensureFcmToken()
            }
        }
    }

    fun onLocationPermissionGranted() = refreshLocation()

    fun onNetworkAvailable() {
        shoutRepository.reconnectNow()
        shoutRepository.ensureFcmToken()
    }

    fun onAppResumed() {
        shoutRepository.reconnectNow()
        shoutRepository.ensureFcmToken()
        refreshLocation()
    }

    fun clearError() {
        _errorMessage.value = null
    }

    private fun refreshLocation() {
        viewModelScope.launch { shoutRepository.refreshLocation() }
    }

    override fun onCleared() {
        shoutRepository.disconnect()
    }
}
