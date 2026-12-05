package com.shoutboxapp.shoutbox.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Calls [block] until it succeeds, waiting longer after each failure:
 * [initialDelayMs], then double that, and so on, never more than [maxDelayMs].
 *
 * [onFailure] is told about each failed attempt (useful for logging). Cancelling the coroutine
 * stops the retries.
 */
suspend fun <T> retryWithBackoff(
    initialDelayMs: Long = 2_000,
    maxDelayMs: Long = 60_000,
    onFailure: (attempt: Int, error: Exception, nextDelayMs: Long) -> Unit = { _, _, _ -> },
    block: suspend () -> T,
): T {
    var delayMs = initialDelayMs
    var attempt = 1
    while (true) {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e // being cancelled is not a failure; stop retrying
        } catch (e: Exception) {
            onFailure(attempt, e, delayMs)
            delay(delayMs)
            delayMs = (delayMs * 2).coerceAtMost(maxDelayMs)
            attempt++
        }
    }
}
