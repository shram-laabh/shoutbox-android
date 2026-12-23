package com.shoutboxapp.shoutbox.data.remote.v2

import com.shoutboxapp.shoutbox.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V2ErrorMessagesTest {

    @Test
    fun `user-facing codes get their own message`() {
        assertEquals(R.string.error_username_taken, V2Error.Server(ErrorCode.USERNAME_TAKEN, null).messageRes())
        assertEquals(R.string.error_username_invalid, ErrorCode.USERNAME_INVALID.messageRes())
        assertEquals(R.string.error_not_connected, V2Error.NotConnected.messageRes())
    }

    @Test
    fun `app-side mistakes and unknown codes get the generic message`() {
        listOf(ErrorCode.BAD_REQUEST, ErrorCode.NOT_AUTHENTICATED, ErrorCode.ALREADY_AUTHENTICATED, ErrorCode.UNKNOWN)
            .forEach { assertEquals(it.name, R.string.error_generic, it.messageRes()) }
        assertEquals(R.string.error_generic, V2Error.BadReply.messageRes())
    }

    @Test
    fun `network trouble and INTERNAL can be retried, rule violations can't`() {
        assertTrue(V2Error.Timeout.isRetryable)
        assertTrue(V2Error.ConnectionLost.isRetryable)
        assertTrue(V2Error.Server(ErrorCode.INTERNAL, null).isRetryable)
        assertFalse(V2Error.Server(ErrorCode.USERNAME_TAKEN, null).isRetryable)
        assertFalse(V2Error.BadReply.isRetryable)
    }
}
