package com.shoutboxapp.shoutbox.data

import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.shoutboxapp.shoutbox.data.local.NotificationDao
import com.shoutboxapp.shoutbox.data.local.NotificationEntity
import com.shoutboxapp.shoutbox.data.remote.ChatRequest
import com.shoutboxapp.shoutbox.data.remote.Protocol
import com.shoutboxapp.shoutbox.data.remote.RegisterRequest
import com.shoutboxapp.shoutbox.data.remote.ServerEvent
import com.shoutboxapp.shoutbox.data.remote.ShoutboxSocket
import com.shoutboxapp.shoutbox.location.LatLng
import com.shoutboxapp.shoutbox.location.LocationProvider
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ShoutRepository"
private const val FCM_TOKEN_TIMEOUT_MS = 20_000L

enum class SendResult { SENT, NO_LOCATION, NOT_CONNECTED, NOT_REGISTERED }

/**
 * Everything to do with shouts: sending them, receiving them and storing them.
 *
 * Incoming shouts are saved to Room, and [messages] reads them back from Room. The database is
 * the single source of truth, so a message is never shown twice.
 */
@Singleton
class ShoutRepository @Inject constructor(
    private val socket: ShoutboxSocket,
    private val messageDao: NotificationDao,
    private val locationProvider: LocationProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val fcmToken = MutableStateFlow<String?>(null)
    private val location = MutableStateFlow<LatLng?>(null)

    val isConnected: StateFlow<Boolean> = socket.isConnected

    private val _nearbyUsers = MutableStateFlow(0)
    val nearbyUsers: StateFlow<Int> = _nearbyUsers.asStateFlow()

    /** The latest 100 messages, oldest first. */
    val messages: Flow<List<ChatMessage>> = messageDao.getTop100Notifications().map { rows ->
        rows.asReversed().map { ChatMessage(it.title, it.message, it.distance, it.timestamp) }
    }

    init {
        scope.launch {
            socket.incoming.collect { handleServerMessage(it) }
        }
        // Register with the server each time a connection opens and we have both a token and a
        // location. This also re-registers after a reconnect or a location change.
        scope.launch {
            combine(socket.isConnected, fcmToken.filterNotNull(), location.filterNotNull()) { connected, token, loc ->
                if (connected) {
                    socket.send(Protocol.encode(RegisterRequest(loc.latitude, loc.longitude, token)))
                }
            }.collect {}
        }
    }

    fun connect() = socket.connect()
    fun disconnect() = socket.disconnect()
    fun reconnectNow() = socket.reconnectNow()

    private var tokenJob: Job? = null

    /**
     * Makes sure we have the Firebase push token, which the server needs before it accepts us.
     * Fetching it can fail (no network, Google services briefly unavailable), so it keeps retrying
     * with growing waits. Calling this again (e.g. when the network comes back) restarts the
     * retries straight away instead of waiting out the current delay. Does nothing once we have it.
     */
    fun ensureFcmToken() {
        if (fcmToken.value != null) return
        tokenJob?.cancel()
        tokenJob = scope.launch {
            fcmToken.value = retryWithBackoff(
                onFailure = { attempt, e, nextMs ->
                    Log.w(TAG, "Fetching FCM token failed (attempt $attempt), retrying in ${nextMs}ms: $e")
                },
            ) {
                // Firebase can leave the request hanging for minutes when it can't reach Google,
                // so give each attempt a time limit and count running out as a failure.
                withTimeoutOrNull(FCM_TOKEN_TIMEOUT_MS) { FirebaseMessaging.getInstance().token.await() }
                    ?: throw IOException("Timed out after ${FCM_TOKEN_TIMEOUT_MS}ms")
            }
            Log.d(TAG, "Got FCM token")
        }
    }

    /**
     * Firebase replaced our push token (it does this occasionally, e.g. after app data is cleared).
     * Storing it makes the registration above run again on the current connection, so the server
     * pushes to the new token instead of the dead old one.
     */
    fun onNewFcmToken(token: String) {
        tokenJob?.cancel() // any fetch still retrying is no longer needed
        fcmToken.value = token
        Log.d(TAG, "FCM token changed; re-registering with the server")
    }

    /** Fetches the device location. Returns false if it couldn't (usually: no permission). */
    suspend fun refreshLocation(): Boolean {
        val latest = locationProvider.currentLocation() ?: return false
        location.value = latest
        return true
    }

    fun sendShout(username: String, text: String): SendResult {
        val loc = location.value ?: return SendResult.NO_LOCATION
        // Without the token we haven't registered, so the server won't send the shout back to us
        // (or, possibly, to anyone). Say so instead of letting it vanish.
        if (fcmToken.value == null) return SendResult.NOT_REGISTERED
        val sent = socket.send(Protocol.encode(ChatRequest(username, loc.latitude, loc.longitude, text)))
        return if (sent) SendResult.SENT else SendResult.NOT_CONNECTED
    }

    private suspend fun handleServerMessage(text: String) {
        when (val event = Protocol.parse(text)) {
            is ServerEvent.Chat -> {
                _nearbyUsers.value = event.nearbyUsers
                messageDao.insert(
                    NotificationEntity(
                        title = event.username,
                        message = event.message,
                        distance = event.distanceKm,
                        timestamp = System.currentTimeMillis(),
                    )
                )
                messageDao.deleteOldEntries()
            }
            is ServerEvent.NearbyCount -> _nearbyUsers.value = event.nearbyUsers
            null -> Log.w(TAG, "Ignoring unrecognised message: $text")
        }
    }
}
