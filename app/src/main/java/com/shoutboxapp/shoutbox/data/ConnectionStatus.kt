package com.shoutboxapp.shoutbox.data

/** What the connection banner says (screens/ConnectionBanner). */
enum class ConnectionStatus {
    /** Logged in to the server: nothing to show. */
    ONLINE,

    /** The phone has internet, but the server connection or login isn't ready yet (or is being retried). */
    CONNECTING,

    /** The phone has no internet. */
    OFFLINE,
}

/**
 * [networkOnline]: the phone has internet; [ready]: the server connection is open and logged in. No internet wins:
 * a WebSocket can look open for a while after the network is gone, until it notices.
 */
fun connectionStatus(networkOnline: Boolean, ready: Boolean): ConnectionStatus = when {
    !networkOnline -> ConnectionStatus.OFFLINE
    ready -> ConnectionStatus.ONLINE
    else -> ConnectionStatus.CONNECTING
}
