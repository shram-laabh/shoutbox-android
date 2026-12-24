package com.shoutboxapp.shoutbox.data.remote.v2

import android.util.Log
import com.shoutboxapp.shoutbox.data.remote.FrameTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "V2Client"
private const val DEFAULT_REPLY_TIMEOUT_MS = 15_000L

/**
 * Talks protocol v2 (docs/api/wire-format.md) over a [FrameTransport].
 *
 * - [call] sends one request and waits for its reply: each request gets a fresh `requestId`, and the
 *   server's reply carries the same id, so replies are matched to the right caller even when several
 *   requests are in flight.
 * - [pushes] emits what the server sends on its own (new chat messages).
 *
 * It doesn't log in or reconnect by itself: whoever uses it (M3) calls [connect] and sends `tokenAuth`
 * / `userAuth` on every new connection.
 */
class V2Client(
    private val transport: FrameTransport,
    scope: CoroutineScope,
    private val replyTimeoutMs: Long = DEFAULT_REPLY_TIMEOUT_MS,
    private val log: (String) -> Unit = { Log.d(TAG, it) },
) {
    val isConnected: StateFlow<Boolean> = transport.isConnected

    private val _pushes = MutableSharedFlow<Push>(extraBufferCapacity = 64)
    val pushes: SharedFlow<Push> = _pushes.asSharedFlow()

    private val nextRequestId = AtomicLong(0)

    /** Requests waiting for their reply, by requestId. Completed with null if the connection drops. */
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Frame?>>()

    init {
        scope.launch { transport.incoming.collect(::onFrame) }
        // Replies belong to the connection the request went out on; once it's gone they won't come.
        scope.launch { transport.isConnected.collect { connected -> if (!connected) failPending() } }
    }

    fun connect() = transport.connect()

    fun disconnect() = transport.disconnect()

    fun reconnectNow() = transport.reconnectNow()

    /** See [com.shoutboxapp.shoutbox.data.remote.FrameTransport.restart]. */
    fun restart() = transport.restart()

    /**
     * Sends [request] as [op] and waits for the reply. Never throws for network or server problems:
     * those come back as [V2Result.Failed].
     */
    suspend fun <Req, Reply> call(op: Operation<Req, Reply>, request: Req): V2Result<Reply> {
        val requestId = "r${nextRequestId.incrementAndGet()}"
        val reply = CompletableDeferred<Frame?>()
        pending[requestId] = reply // before sending, so even an instant reply finds its caller
        try {
            if (!transport.send(V2Wire.encodeRequest(op, requestId, request))) {
                return V2Result.Failed(V2Error.NotConnected)
            }
            val frame = withTimeoutOrNull(replyTimeoutMs) { reply.await() }
                ?: return V2Result.Failed(if (reply.isCompleted) V2Error.ConnectionLost else V2Error.Timeout)
            return readReply(op, frame)
        } finally {
            pending.remove(requestId)
        }
    }

    private fun <Reply> readReply(op: Operation<*, Reply>, frame: Frame): V2Result<Reply> {
        if (frame.isError) {
            return V2Result.Failed(V2Error.Server(ErrorCode.fromWire(frame.code), frame.message, frame.mutedUntil))
        }
        if (frame.type != op.okType) {
            log("Reply to ${op.type} has type ${frame.type}")
            return V2Result.Failed(V2Error.BadReply)
        }
        val payload = V2Wire.decodePayload(op, frame) ?: run {
            log("Can't read the payload of ${frame.type}")
            return V2Result.Failed(V2Error.BadReply)
        }
        return V2Result.Ok(payload)
    }

    private fun onFrame(text: String) {
        val frame = V2Wire.decodeFrame(text) ?: return log("Ignoring a frame that isn't an envelope")
        val requestId = frame.requestId
        when {
            requestId != null -> pending[requestId]?.complete(frame)
                ?: log("No one is waiting for ${frame.type} $requestId (timed out?)")
            frame.isError -> log("Server error not tied to a request: ${frame.code} ${frame.message}")
            else -> V2Wire.decodePush(frame)?.let { _pushes.tryEmit(it) }
                ?: log("Ignoring push ${frame.type}")
        }
    }

    private fun failPending() {
        pending.values.forEach { it.complete(null) }
    }
}
