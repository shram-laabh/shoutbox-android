package com.shoutboxapp.shoutbox.data.remote

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A connection that moves text frames in and out and knows nothing about what they mean.
 * [ShoutboxSocket] is the real one; tests use a fake.
 */
interface FrameTransport {
    val isConnected: StateFlow<Boolean>

    /** Every text frame received. */
    val incoming: SharedFlow<String>

    /** Connects and keeps reconnecting until [disconnect]. */
    fun connect()

    fun disconnect()

    /** If a connection is wanted but down, tries again right away instead of waiting out the backoff. */
    fun reconnectNow()

    /**
     * If a connection is wanted, drops the current one, even one that still looks open, and opens a fresh one. For
     * when the network came back: a connection from before is probably dead, but would only notice after a timeout.
     */
    fun restart() = reconnectNow()

    /** Sends [text]. Returns false if there is no open connection. */
    fun send(text: String): Boolean
}
