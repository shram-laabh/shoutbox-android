package com.shoutboxapp.shoutbox.data.remote.v2

import com.shoutboxapp.shoutbox.data.remote.FrameTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class V2ClientTest {

    /** Stands in for the WebSocket: records what is sent and lets the test play the server. */
    private class FakeTransport : FrameTransport {
        override val isConnected = MutableStateFlow(true)
        override val incoming = MutableSharedFlow<String>(extraBufferCapacity = 16)
        val sent = mutableListOf<String>()
        override fun connect() {}
        override fun disconnect() {}
        override fun send(text: String): Boolean {
            if (!isConnected.value) return false
            sent += text
            return true
        }

        fun requestIdOf(index: Int): String =
            Json.parseToJsonElement(sent[index]).jsonObject["requestId"]!!.jsonPrimitive.content

        suspend fun receive(text: String) = incoming.emit(text)
    }

    private val transport = FakeTransport()
    private val logged = mutableListOf<String>()

    private fun TestScope.newClient() = V2Client(
        transport,
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
        replyTimeoutMs = 5_000,
        log = { logged += it },
    )

    private val sendHi = SendMessageRequest(channelId = NEARBY_CHANNEL_ID, text = "hi", replyOf = null)

    @Test
    fun `reply is matched to its request`() = runTest {
        val client = newClient()
        val call = async { client.call(Operations.sendMessage, sendHi) }
        runCurrent()
        val id = transport.requestIdOf(0)
        transport.receive("""{"type":"sendMessage.ok","requestId":"$id","payload":{"messageId":"m1","timestamp":9}}""")
        assertEquals(V2Result.Ok(SendMessageReply("m1", 9)), call.await())
    }

    @Test
    fun `replies arriving out of order reach the right callers`() = runTest {
        val client = newClient()
        val first = async { client.call(Operations.setUsername, SetUsernameRequest("asha")) }
        val second = async { client.call(Operations.sendMessage, sendHi) }
        runCurrent()
        val (id1, id2) = transport.requestIdOf(0) to transport.requestIdOf(1)
        assertNotEquals(id1, id2)
        transport.receive("""{"type":"sendMessage.ok","requestId":"$id2","payload":{"messageId":"m2","timestamp":1}}""")
        transport.receive("""{"type":"setUsername.ok","requestId":"$id1","payload":{"username":"asha"}}""")
        assertEquals(V2Result.Ok(SetUsernameReply("asha")), first.await())
        assertEquals(V2Result.Ok(SendMessageReply("m2", 1)), second.await())
    }

    @Test
    fun `error reply becomes a Server error with its code`() = runTest {
        val client = newClient()
        val call = async { client.call(Operations.setUsername, SetUsernameRequest("asha")) }
        runCurrent()
        transport.receive("""{"type":"error","requestId":"${transport.requestIdOf(0)}","code":"USERNAME_TAKEN","message":"taken"}""")
        assertEquals(V2Result.Failed(V2Error.Server(ErrorCode.USERNAME_TAKEN, "taken")), call.await())
    }

    @Test
    fun `no connection fails at once`() = runTest {
        transport.isConnected.value = false
        val client = newClient()
        assertEquals(V2Result.Failed(V2Error.NotConnected), client.call(Operations.logout, Empty))
    }

    @Test
    fun `no reply in time is a Timeout`() = runTest {
        val client = newClient()
        val call = async { client.call(Operations.logout, Empty) }
        advanceTimeBy(5_001)
        assertEquals(V2Result.Failed(V2Error.Timeout), call.await())
    }

    @Test
    fun `connection dropping fails waiting requests`() = runTest {
        val client = newClient()
        val call = async { client.call(Operations.logout, Empty) }
        runCurrent()
        transport.isConnected.value = false
        assertEquals(V2Result.Failed(V2Error.ConnectionLost), call.await())
    }

    @Test
    fun `reply of the wrong type is a BadReply`() = runTest {
        val client = newClient()
        val call = async { client.call(Operations.logout, Empty) }
        runCurrent()
        transport.receive("""{"type":"setUsername.ok","requestId":"${transport.requestIdOf(0)}","payload":{"username":"x"}}""")
        assertEquals(V2Result.Failed(V2Error.BadReply), call.await())
    }

    @Test
    fun `pushes come out of pushes, other frames are dropped`() = runTest {
        val client = newClient()
        val push = async { client.pushes.first() }
        runCurrent()
        transport.receive("not json")
        transport.receive("""{"type":"zoneChanged","payload":{}}""")
        transport.receive("""{"type":"error","requestId":null,"code":"BAD_REQUEST","message":"bad JSON"}""")
        transport.receive("""{"type":"logout.ok","requestId":"r999","payload":{}}""")
        transport.receive(
            """{"type":"message","payload":{"messageId":"m1","channelId":"nearby","senderId":"1",
              "senderUsername":"asha","text":"hi","replyOf":null,"timestamp":5}}""",
        )
        assertEquals(Push.Message(MessagePush("m1", "nearby", "1", "asha", "hi", null, 5)), push.await())
        assertEquals(4, logged.size)
    }
}
