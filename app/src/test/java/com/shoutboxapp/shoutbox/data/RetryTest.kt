package com.shoutboxapp.shoutbox.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

// runTest uses a virtual clock, so the waits below take no real time.
@OptIn(ExperimentalCoroutinesApi::class)
class RetryTest {

    @Test
    fun `returns at once when the first attempt succeeds`() = runTest {
        var calls = 0
        val result = retryWithBackoff { calls++; "token" }
        assertEquals("token", result)
        assertEquals(1, calls)
        assertEquals(0, currentTime)
    }

    @Test
    fun `retries after failures, doubling the wait`() = runTest {
        val waits = mutableListOf<Long>()
        var calls = 0
        val result = retryWithBackoff(
            initialDelayMs = 2_000,
            onFailure = { _, _, next -> waits += next },
        ) {
            calls++
            if (calls < 4) throw IOException("SERVICE_NOT_AVAILABLE")
            "token"
        }
        assertEquals("token", result)
        assertEquals(4, calls)
        assertEquals(listOf(2_000L, 4_000L, 8_000L), waits)
        assertEquals(14_000, currentTime)
    }

    @Test
    fun `wait never exceeds the maximum`() = runTest {
        val waits = mutableListOf<Long>()
        var calls = 0
        retryWithBackoff(
            initialDelayMs = 2_000,
            maxDelayMs = 10_000,
            onFailure = { _, _, next -> waits += next },
        ) {
            calls++
            if (calls < 6) throw IOException()
            Unit
        }
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 10_000L, 10_000L), waits)
    }

    @Test
    fun `an attempt that times out is retried, not treated as cancellation`() = runTest {
        // Same pattern ShoutRepository uses: withTimeoutOrNull + throw, because a plain withTimeout
        // throws a CancellationException, which would stop the retries for good.
        var calls = 0
        val result = retryWithBackoff(initialDelayMs = 1_000) {
            calls++
            withTimeoutOrNull(5_000) { if (calls < 3) awaitCancellation() else "token" }
                ?: throw IOException("timed out")
        }
        assertEquals("token", result)
        assertEquals(3, calls)
        assertEquals(5_000L + 1_000 + 5_000 + 2_000, currentTime)
    }

    @Test
    fun `cancelling stops the retries`() = runTest {
        var calls = 0
        val job = launch { retryWithBackoff(initialDelayMs = 1_000) { calls++; throw IOException() } }
        runCurrent()
        assertEquals(1, calls)
        job.cancel()
        advanceTimeBy(60_000)
        assertEquals(1, calls)
        assertTrue(job.isCancelled)
        assertFalse(job.isActive)
    }
}
