package com.shoutboxapp.shoutbox.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionStatusTest {
    @Test
    fun `logged in is online, no internet is offline, else connecting`() {
        assertEquals(ConnectionStatus.ONLINE, connectionStatus(networkOnline = true, ready = true))
        assertEquals(ConnectionStatus.OFFLINE, connectionStatus(networkOnline = false, ready = false))
        assertEquals(ConnectionStatus.CONNECTING, connectionStatus(networkOnline = true, ready = false))
        // The socket can look open for a while after the network is gone.
        assertEquals(ConnectionStatus.OFFLINE, connectionStatus(networkOnline = false, ready = true))
    }
}
