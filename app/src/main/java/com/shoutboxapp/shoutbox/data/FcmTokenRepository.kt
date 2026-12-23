package com.shoutboxapp.shoutbox.data

import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FcmTokenRepository"
private const val FCM_TOKEN_TIMEOUT_MS = 20_000L

/**
 * The Firebase push (FCM) token, which the server needs to send notifications to this phone.
 * Sent to the server at login and with `updateFcmToken` ([com.shoutboxapp.shoutbox.data.auth.SessionManager]).
 */
@Singleton
class FcmTokenRepository @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _token = MutableStateFlow<String?>(null)
    /** The current token, or null until it has been fetched. Changes when Firebase issues a new one. */
    val token: StateFlow<String?> = _token.asStateFlow()

    private var fetchJob: Job? = null

    /**
     * Makes sure we have the token. Fetching it can fail (no network, Google services briefly
     * unavailable), so it keeps retrying with growing waits. Calling this again (e.g. when the
     * network comes back) restarts the retries straight away instead of waiting out the current
     * delay. Does nothing once we have it.
     */
    fun ensure() {
        if (_token.value != null) return
        fetchJob?.cancel()
        fetchJob = scope.launch {
            val fetched = retryWithBackoff(
                onFailure = { attempt, e, nextMs ->
                    Log.w(TAG, "Fetching FCM token failed (attempt $attempt), retrying in ${nextMs}ms: $e")
                },
            ) {
                // Firebase can leave the request hanging for minutes when it can't reach Google,
                // so give each attempt a time limit and count running out as a failure.
                withTimeoutOrNull(FCM_TOKEN_TIMEOUT_MS) { FirebaseMessaging.getInstance().token.await() }
                    ?: throw IOException("Timed out after ${FCM_TOKEN_TIMEOUT_MS}ms")
            }
            // A newer token from onNewToken wins over one fetched at the same time.
            _token.compareAndSet(null, fetched)
            Log.d(TAG, "Got FCM token")
        }
    }

    /** Firebase issued a new token (called from PushNotificationService.onNewToken). */
    fun onNewToken(token: String) {
        fetchJob?.cancel()
        _token.value = token
    }
}
