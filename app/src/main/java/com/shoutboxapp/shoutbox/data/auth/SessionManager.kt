package com.shoutboxapp.shoutbox.data.auth

import android.util.Log
import com.shoutboxapp.shoutbox.data.remote.v2.Empty
import com.shoutboxapp.shoutbox.data.remote.v2.ErrorCode
import com.shoutboxapp.shoutbox.data.remote.v2.Operations
import com.shoutboxapp.shoutbox.data.remote.v2.SetUsernameReply
import com.shoutboxapp.shoutbox.data.remote.v2.SetUsernameRequest
import com.shoutboxapp.shoutbox.data.remote.v2.TokenAuthRequest
import com.shoutboxapp.shoutbox.data.remote.v2.UpdateFcmTokenRequest
import com.shoutboxapp.shoutbox.data.remote.v2.UserAuthRequest
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import com.shoutboxapp.shoutbox.data.remote.v2.isRetryable
import com.shoutboxapp.shoutbox.location.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "SessionManager"
private const val DEFAULT_WAIT_MS = 15_000L
private const val RETRY_START_MS = 2_000L
private const val RETRY_MAX_MS = 60_000L
private const val LOCATION_REFRESH_MS = 5_000L

/** Who is logged in, as far as the app knows. */
sealed interface SessionState {
    /** Still reading the saved session. */
    data object Loading : SessionState

    /** Nobody is logged in: show the phone number screen. */
    data object SignedOut : SessionState

    /** Logged in. A null [username] means the username screen comes next. */
    data class SignedIn(val userId: String, val username: String?) : SessionState
}

/** The outcome of [SessionManager.completeSignIn]. */
sealed interface SignInResult {
    data class Ok(val user: SessionState.SignedIn) : SignInResult

    /** Nobody is signed in with Firebase (do the phone + OTP steps first). */
    data object NotSignedInToFirebase : SignInResult

    /** Firebase couldn't be reached for an ID token. Worth retrying. */
    data object FirebaseUnavailable : SignInResult

    /** No device location yet (permission missing?); login needs one. */
    data object NoLocation : SignInResult

    /** The backend didn't log us in; FIREBASE_TOKEN_INVALID also signs out of Firebase. */
    data class Failed(val error: V2Error) : SignInResult
}

/**
 * Logs in to the backend over protocol v2 (docs/api/wire-format.md, "Login operations") and keeps
 * the connection logged in:
 *
 * - The connection is open only while the app is [start]ed and someone is signed in (or a first
 *   sign-in is in progress), so a signed-out app doesn't keep a connection the server would close.
 * - On every new connection it sends `tokenAuth` with the saved access token. If the server says
 *   TOKEN_INVALID it quietly gets a Firebase ID token and sends `userAuth` on the same connection;
 *   only if that fails too does it sign out (→ phone number screen).
 * - Network and server trouble is retried with growing waits.
 * - A new FCM token is sent with `updateFcmToken`.
 * - The zone is fixed while the app is on screen (wire-format.md "Zones"): the first login after [start] takes the
 *   current location, and every reconnect until the next [start] sends that same location ([loginLocation]), so
 *   walking across a zone border or a dropped connection doesn't change the zone. [zone] is the login reply's zone.
 *
 * [isReady] says whether the current connection is logged in, i.e. whether other requests
 * (sendMessage, setUsername) can be sent.
 */
class SessionManager(
    private val client: V2Client,
    private val store: SessionStore,
    private val firebase: FirebaseIdTokens,
    private val location: StateFlow<LatLng?>,
    private val fcmToken: StateFlow<String?>,
    scope: CoroutineScope,
    /** Reads the device location again (into [location]); called before the first login after [start]. */
    private val refreshLocation: suspend () -> Unit = {},
    private val waitMs: Long = DEFAULT_WAIT_MS,
    private val log: (String) -> Unit = { Log.d(TAG, it) },
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    /** True once the current connection is logged in; false again when it drops. */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _zone = MutableStateFlow<Zone?>(null)
    /** The zone of the last login; null before the first one and after signing out. */
    val zone: StateFlow<Zone?> = _zone.asStateFlow()

    private val _loginLocation = MutableStateFlow<LatLng?>(null)
    /** The location sent at login, reused until the app comes back from the background (also for `listChannels`). */
    val loginLocation: StateFlow<LatLng?> = _loginLocation.asStateFlow()

    private val started = MutableStateFlow(false)
    private val signingIn = MutableStateFlow(false)

    @Volatile private var session: StoredSession? = null

    /** The FCM token the server has for us on this connection, so it isn't sent twice. */
    @Volatile private var sentFcmToken: String? = null

    /** One login at a time: a second one on a logged-in connection gets ALREADY_AUTHENTICATED. */
    private val loginMutex = Mutex()

    init {
        scope.launch {
            session = store.read()
            _state.value = session.toState()
            // Only react to the connection once the saved session is known.
            launch { openConnectionWhenNeeded() }
            launch {
                client.isConnected.collectLatest { connected ->
                    _isReady.value = false // a new or closed connection isn't logged in yet
                    if (connected) autoLogin() // cancelled if the connection drops meanwhile
                }
            }
            launch { sendFcmTokenUpdates() }
        }
    }

    /** The app is in use: keep a logged-in connection while someone is signed in. The next login reads a fresh location. */
    fun start() {
        _loginLocation.value = null
        started.value = true
    }

    /** The app is no longer in use: close the connection. */
    fun stop() {
        started.value = false
    }

    /** The network is back or the app was resumed: if the connection is down, retry it now. */
    fun reconnectNow() = client.reconnectNow()

    /** The network came back after being lost: a fresh connection (the old one is probably dead), then login. */
    fun restartConnection() = client.restart()

    /**
     * First login, right after the user signed in with Firebase (phone + OTP): sends `userAuth`.
     * Opens the connection if needed and waits up to 15 s each for it and for a location.
     */
    suspend fun completeSignIn(): SignInResult {
        signingIn.value = true
        try {
            _state.first { it != SessionState.Loading }
            withTimeoutOrNull(waitMs) { client.isConnected.first { it } }
                ?: return SignInResult.Failed(V2Error.NotConnected)
            val loc = withTimeoutOrNull(waitMs) { locationForLogin() } ?: return SignInResult.NoLocation
            return login(loc)
        } finally {
            signingIn.value = false
        }
    }

    /** Chooses the username (once; it can't be changed). */
    suspend fun setUsername(username: String): V2Result<SetUsernameReply> {
        if (!_isReady.value) return V2Result.Failed(V2Error.NotConnected)
        val result = client.call(Operations.setUsername, SetUsernameRequest(username))
        if (result is V2Result.Ok) {
            session?.copy(username = result.value.username)?.let { updated ->
                store.save(updated)
                session = updated
                _state.value = updated.toState()
            }
        }
        return result
    }

    /** Logs out: the server revokes the access token; the app forgets it and signs out of Firebase. */
    suspend fun logout() {
        if (_isReady.value) {
            // Best effort: if it doesn't reach the server, the token still can't be used from this phone.
            val result = client.call(Operations.logout, Empty)
            if (result is V2Result.Failed) log("logout request failed: ${result.error}")
        }
        signOutLocally()
    }

    /**
     * Deletes the account on the server for good (wire-format.md `deleteAccount`), then signs out here like [logout].
     * Needs the connection: unlike logout, nothing happens on this phone if the server didn't confirm it.
     */
    suspend fun deleteAccount(): V2Result<Empty> {
        if (!_isReady.value) return V2Result.Failed(V2Error.NotConnected)
        val result = client.call(Operations.deleteAccount, Empty)
        if (result is V2Result.Ok) signOutLocally()
        return result
    }

    private suspend fun openConnectionWhenNeeded() {
        combine(started, signingIn, _state) { started, signingIn, state ->
            signingIn || (started && state is SessionState.SignedIn)
        }.distinctUntilChanged().collect { wanted ->
            if (wanted) client.connect() else client.disconnect()
        }
    }

    /** Logs a new connection in with the saved session, retrying while it can still work. */
    private suspend fun autoLogin() {
        var retryMs = RETRY_START_MS
        // No saved session: a first sign-in is in progress, and completeSignIn sends userAuth itself.
        while (session != null) {
            val loc = locationForLogin()
            val result = login(loc)
            if (!result.worthRetrying) {
                if (result !is SignInResult.Ok) log("Login failed: $result")
                return
            }
            log("Login failed ($result), retrying in ${retryMs}ms")
            delay(retryMs)
            retryMs = (retryMs * 2).coerceAtMost(RETRY_MAX_MS)
        }
    }

    /**
     * The location to log in with: the pinned [loginLocation] on a reconnect; otherwise (first login after [start])
     * a fresh reading, waiting up to 5 s for it, so a user who moved while the app was in the background gets the new
     * zone. Falls back to the last known location.
     */
    private suspend fun locationForLogin(): LatLng {
        _loginLocation.value?.let { return it }
        withTimeoutOrNull(LOCATION_REFRESH_MS) { refreshLocation() }
        return location.filterNotNull().first()
    }

    private suspend fun login(fresh: LatLng): SignInResult = loginMutex.withLock {
        val current = _state.value
        if (_isReady.value && current is SessionState.SignedIn) return SignInResult.Ok(current)
        val loc = _loginLocation.value ?: fresh.also { _loginLocation.value = it }

        val fcm = fcmToken.value
        session?.let { saved ->
            val request = TokenAuthRequest(saved.accessToken, loc.latitude, loc.longitude, fcm)
            when (val result = client.call(Operations.tokenAuth, request)) {
                is V2Result.Ok -> return loggedIn(
                    saved.copy(userId = result.value.userId, username = result.value.username),
                    fcm,
                    result.value.zone,
                )
                is V2Result.Failed -> {
                    if (result.error.code != ErrorCode.TOKEN_INVALID) return SignInResult.Failed(result.error)
                    log("Access token no longer valid; logging in again with Firebase")
                }
            }
        }
        return userAuth(loc, fcm)
    }

    // Call with loginMutex held.
    private suspend fun userAuth(loc: LatLng, fcm: String?): SignInResult {
        val idToken = try {
            firebase.idToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Can't get a Firebase ID token: $e")
            return SignInResult.FirebaseUnavailable
        } ?: run {
            signOutLocally()
            return SignInResult.NotSignedInToFirebase
        }

        val request = UserAuthRequest(idToken, loc.latitude, loc.longitude, fcm)
        return when (val result = client.call(Operations.userAuth, request)) {
            is V2Result.Ok -> {
                val reply = result.value
                val accessToken = reply.accessToken ?: return SignInResult.Failed(V2Error.BadReply)
                loggedIn(StoredSession(accessToken, reply.userId, reply.username), fcm, reply.zone)
            }
            is V2Result.Failed -> {
                if (result.error.code == ErrorCode.FIREBASE_TOKEN_INVALID) signOutLocally()
                SignInResult.Failed(result.error)
            }
        }
    }

    private suspend fun loggedIn(saved: StoredSession, fcm: String?, zone: Zone?): SignInResult.Ok {
        store.save(saved)
        session = saved
        sentFcmToken = fcm
        _zone.value = zone
        val signedIn = SessionState.SignedIn(saved.userId, saved.username)
        _state.value = signedIn
        _isReady.value = true
        return SignInResult.Ok(signedIn)
    }

    private suspend fun signOutLocally() {
        session = null
        sentFcmToken = null
        _zone.value = null
        _loginLocation.value = null
        store.clear()
        firebase.signOut()
        _isReady.value = false
        _state.value = SessionState.SignedOut // this also closes the connection
    }

    private suspend fun sendFcmTokenUpdates() {
        combine(_isReady, fcmToken) { ready, token -> token.takeIf { ready } }.collectLatest { token ->
            if (token == null || token == sentFcmToken) return@collectLatest
            when (val result = client.call(Operations.updateFcmToken, UpdateFcmTokenRequest(token))) {
                is V2Result.Ok -> sentFcmToken = token
                // The next tokenAuth carries the new token anyway.
                is V2Result.Failed -> log("updateFcmToken failed: ${result.error}")
            }
        }
    }

    /** The server's error code, or null if the failure wasn't a server error reply. */
    private val V2Error.code: ErrorCode? get() = (this as? V2Error.Server)?.code

    private fun StoredSession?.toState(): SessionState =
        this?.let { SessionState.SignedIn(it.userId, it.username) } ?: SessionState.SignedOut

    private val SignInResult.worthRetrying: Boolean
        get() = when (this) {
            is SignInResult.Failed -> error.isRetryable
            SignInResult.FirebaseUnavailable -> true
            is SignInResult.Ok, SignInResult.NotSignedInToFirebase, SignInResult.NoLocation -> false
        }
}
