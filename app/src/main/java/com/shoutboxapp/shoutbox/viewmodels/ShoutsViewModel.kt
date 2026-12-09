package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.NameRepository
import com.shoutboxapp.shoutbox.data.SendResult
import com.shoutboxapp.shoutbox.data.ShoutRepository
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
    private val nameRepository: NameRepository,
) : ViewModel() {

    val state: StateFlow<ShoutsState> = combine(
        shoutRepository.messages,
        shoutRepository.isConnected,
        shoutRepository.nearbyUsers,
        nameRepository.name,
    ) { messages, connected, nearby, name ->
        ShoutsState(chatHistory = messages, isConnected = connected, nearbyUsersNum = nearby, username = name.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShoutsState())

    private val _errorMessage = MutableStateFlow<String?>(null)
    /** A one-off message for the UI to show as a toast, then clear with [clearError]. */
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    init {
        shoutRepository.connect()
        shoutRepository.ensureFcmToken()
        refreshLocation()
    }

    /**
     * Sends a shout. Returns true if it went out, false if it couldn't (an error message is shown),
     * so the screen knows whether to clear the text box or keep it for another try.
     */
    fun sendShout(text: String): Boolean {
        val result = shoutRepository.sendShout(state.value.username, text)
        when (result) {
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
        return result == SendResult.SENT
    }

    fun changeName(name: String) {
        viewModelScope.launch { nameRepository.setName(name) }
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
