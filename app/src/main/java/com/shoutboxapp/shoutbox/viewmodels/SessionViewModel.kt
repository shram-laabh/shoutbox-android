package com.shoutboxapp.shoutbox.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shoutboxapp.shoutbox.data.FcmTokenRepository
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionState
import com.shoutboxapp.shoutbox.location.LocationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Who is logged in, for the whole app: MainActivity picks the screen from [state] (phone login,
 * username, chat). While this ViewModel lives (as long as the activity, across rotations), the
 * v2 connection is kept open for the signed-in user.
 */
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val session: SessionManager,
    private val fcmTokens: FcmTokenRepository,
    private val locations: LocationRepository,
) : ViewModel() {

    val state: StateFlow<SessionState> = session.state

    init {
        session.start()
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

    override fun onCleared() {
        session.stop()
    }
}
