package com.shoutboxapp.shoutbox.data.remote

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import java.net.URI

private const val TAG = "ShoutboxSocket"
private const val INITIAL_RETRY_MS = 1_000L
private const val MAX_RETRY_MS = 30_000L

/**
 * The WebSocket connection to the backend. It only moves text in and out; it doesn't know
 * what the messages mean (that's [com.shoutboxapp.shoutbox.data.remote.v2.V2Client]).
 *
 * After [connect], it stays connected. If the connection drops, it retries after 1s, 2s, 4s
 * and so on, up to 30s between attempts, until [disconnect] is called.
 *
 * One instance per server address ([url]); [com.shoutboxapp.shoutbox.di.SocketModule] creates them.
 */
class ShoutboxSocket(url: String) : FrameTransport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val uri = URI(url)

    private val _isConnected = MutableStateFlow(false)
    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    /** Every text message received from the server. */
    override val incoming: SharedFlow<String> = _incoming.asSharedFlow()

    private val lock = Any()
    private var client: WebSocketClient? = null
    private var reconnectJob: Job? = null
    private var retryDelayMs = INITIAL_RETRY_MS
    private var shouldBeConnected = false

    /** Connects unless already connected or connecting. */
    override fun connect(): Unit = synchronized(lock) {
        shouldBeConnected = true
        openIfNeeded()
    }

    /** Retries right away instead of waiting out the backoff (e.g. the network just came back). */
    override fun reconnectNow(): Unit = synchronized(lock) {
        if (!shouldBeConnected) return
        reconnectJob?.cancel()
        retryDelayMs = INITIAL_RETRY_MS
        openIfNeeded()
    }

    override fun restart(): Unit = synchronized(lock) {
        if (!shouldBeConnected) return
        reconnectJob?.cancel()
        retryDelayMs = INITIAL_RETRY_MS
        val old = client
        client = null
        _isConnected.value = false // so the login runs again on the new connection
        old?.close() // its callbacks are ignored from now on (see createClient)
        openIfNeeded()
    }

    override fun disconnect(): Unit = synchronized(lock) {
        shouldBeConnected = false
        reconnectJob?.cancel()
        val old = client
        client = null
        _isConnected.value = false // the old client's onClose no longer counts (see createClient)
        old?.close()
    }

    /** Sends [text]. Returns false if there is no open connection. */
    override fun send(text: String): Boolean {
        val current = client
        if (current == null || !current.isOpen) return false
        return try {
            current.send(text)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Send failed", e)
            false
        }
    }

    // Call with `lock` held.
    private fun openIfNeeded() {
        val current = client
        // A client that is open or still connecting is left alone.
        if (current != null && !current.isClosed && !current.isClosing) return
        // A WebSocketClient can't be reused after closing, so make a fresh one each time.
        client = createClient().also { it.connect() }
    }

    private fun scheduleReconnect(): Unit = synchronized(lock) {
        if (!shouldBeConnected || reconnectJob?.isActive == true) return
        val wait = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
        Log.d(TAG, "Reconnecting in ${wait}ms")
        reconnectJob = scope.launch {
            delay(wait)
            synchronized(lock) { if (shouldBeConnected) openIfNeeded() }
        }
    }

    /** A new client. Once [restart] or [disconnect] replaced it, its open and close no longer count. */
    private fun createClient(): WebSocketClient = object : WebSocketClient(uri) {
        private fun isCurrent() = client === this

        override fun onOpen(handshakedata: ServerHandshake?) {
            Log.d(TAG, "Connected to $uri")
            synchronized(lock) {
                if (!isCurrent()) return
                retryDelayMs = INITIAL_RETRY_MS
                _isConnected.value = true
            }
        }

        override fun onMessage(message: String?) {
            if (isCurrent()) message?.let { _incoming.tryEmit(it) }
        }

        override fun onClose(code: Int, reason: String?, remote: Boolean) {
            Log.d(TAG, "Closed: code=$code reason=$reason")
            synchronized(lock) {
                if (!isCurrent()) return
                _isConnected.value = false
            }
            scheduleReconnect()
        }

        // The library calls onClose after a connection error, which schedules the retry.
        override fun onError(ex: Exception?) {
            Log.d(TAG, "Socket error: $ex")
        }
    }
}
