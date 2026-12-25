package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.NetworkMonitor
import com.shoutboxapp.shoutbox.data.ConnectionStatus
import com.shoutboxapp.shoutbox.data.FcmTokenRepository
import com.shoutboxapp.shoutbox.data.connectionStatus
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.location.LocationRepository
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
 * Who is logged in, for the whole app: MainActivity picks the screen from [state] (phone login,
 * username, chat). The connection itself is opened and closed by ShoutboxApp (only while the app
 * is on screen).
 */
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val session: SessionManager,
    private val fcmTokens: FcmTokenRepository,
    private val locations: LocationRepository,
    network: NetworkMonitor,
) : ViewModel() {

    val state: StateFlow<SessionState> = session.state

    /** For the connection banner on the channel list and chat screens. */
    val connection: StateFlow<ConnectionStatus> = combine(network.isOnline, session.isReady, ::connectionStatus)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ConnectionStatus.CONNECTING)

    init {
        // Back online after being offline: a fresh connection at once (the old one is probably dead but would only
        // notice after the library's ping timeout, about a minute), instead of waiting for the next backoff step.
        viewModelScope.launch {
            var wasOffline = false
            network.isOnline.collect { online ->
                if (!online) {
                    wasOffline = true
                } else if (wasOffline) {
                    wasOffline = false
                    session.restartConnection()
                    fcmTokens.ensure()
                } else {
                    onNetworkAvailable()
                }
            }
        }
    }

    private val _openChannel = MutableStateFlow<OpenChannel?>(null)
    /** A channel to open once the user is in (from a tapped notification); see [onChannelOpened]. */
    val openChannel: StateFlow<OpenChannel?> = _openChannel.asStateFlow()

    /** A notification was tapped (wire-format.md: its data carries `channelId` and `channelName`). */
    fun onNotificationTapped(channelId: String?, channelName: String?) {
        if (channelId.isNullOrBlank()) return
        _openChannel.value = OpenChannel(channelId, channelName?.takeIf { it.isNotBlank() })
    }

    fun onChannelOpened() {
        _openChannel.value = null
    }

    init {
        fcmTokens.ensure()
        refreshLocation()
    }

    fun onNetworkAvailable() {
        session.reconnectNow()
        fcmTokens.ensure()
    }

    fun onAppResumed() {
        session.reconnectNow()
        fcmTokens.ensure()
        refreshLocation()
    }

    fun onLocationPermissionGranted() = refreshLocation()

    fun logout() {
        viewModelScope.launch { session.logout() }
    }

    private fun refreshLocation() {
        viewModelScope.launch { locations.refresh() }
    }
}

/** A channel to open, with its name for the title until the channel list has it (null for a default channel). */
data class OpenChannel(val channelId: String, val name: String?)
