package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.auth.FakeFirebase
import com.shoutboxapp.shoutbox.data.auth.FakeStore
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.StoredSession
import com.shoutboxapp.shoutbox.data.local.MessageDao
import com.shoutboxapp.shoutbox.data.local.MessageEntity
import com.shoutboxapp.shoutbox.data.remote.FakeTransport
import com.shoutboxapp.shoutbox.data.remote.v2.SendMessageReply
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.location.LatLng
import com.shoutboxapp.shoutbox.screenstates.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ZONE = "873da1012ffffff"
private const val CHANNEL = "$ZONE.0"

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRepositoryTest {

    /** Room stand-in: a list, keyed by messageId like the real table (later duplicates are ignored). */
    private class FakeDao : MessageDao {
        val rows = MutableStateFlow<List<MessageEntity>>(emptyList())
        override suspend fun insert(message: MessageEntity) {
            if (rows.value.none { it.messageId == message.messageId }) rows.value += message
        }
        override fun latest(channelId: String, limit: Int): Flow<List<MessageEntity>> = rows.map { all ->
            all.filter { it.channelId == channelId }.sortedByDescending { it.timestamp }.take(limit)
        }
        override suspend fun newestMessageId(channelId: String): String? = rows.value
            .filter { it.channelId == channelId && it.event == null }
            .maxByOrNull { it.timestamp }?.messageId
        override suspend fun deleteAllButNewest(keep: Int) {
            rows.value = rows.value.sortedByDescending { it.timestamp }.take(keep)
        }
        override suspend fun deleteAll() {
            rows.value = emptyList()
        }
    }

    private val transport = FakeTransport(connected = false, opensOnConnect = true)
    private val dao = FakeDao()
    private var store = FakeStore(StoredSession(accessToken = "access-1", userId = "1234", username = "asha"))

    private lateinit var session: SessionManager

    /** The phone's clock for event lines: each reading is 1 ms later. */
    private var now = 500L

    private suspend fun TestScope.newRepository(loggedIn: Boolean = true): ChatRepository {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val client = V2Client(transport, scope, replyTimeoutMs = 5_000, log = {})
        session = SessionManager(
            client, store, FakeFirebase(), MutableStateFlow(LatLng(1.0, 2.0)), MutableStateFlow("fcm"), scope, log = {},
        )
        val repository = ChatRepository(client, session, dao, scope, clock = { now++ }, log = {})
        if (loggedIn) {
            session.start()
            runCurrent()
            reply(0, """{"accessTokenExpiresAt":1,"userId":"1234","username":"asha",
                "zone":{"zoneId":"$ZONE","kind":"default","zoneName":null}}""")
        }
        return repository
    }

    private suspend fun reply(index: Int, payload: String) {
        transport.receive(
            """{"type":"${transport.typeOf(index)}.ok","requestId":"${transport.requestIdOf(index)}","payload":$payload}""",
        )
    }

    private fun push(id: String, sender: String = "77", name: String = "ravi", text: String = "hi", time: Long = 100) =
        """{"type":"message","payload":{"messageId":"$id","channelId":"$CHANNEL","senderId":"$sender",
           "senderUsername":"$name","text":"$text","replyOf":null,"timestamp":$time}}"""

    @Test
    fun `a pushed message is saved and shown`() = runTest {
        val repository = newRepository()
        transport.receive(push("m1"))
        assertEquals(
            listOf(ChatMessage("m1", "77", "ravi", "hi", 100, isMine = false)),
            repository.messages(CHANNEL).first(),
        )
    }

    @Test
    fun `messages are shown oldest first`() = runTest {
        val repository = newRepository()
        transport.receive(push("m2", time = 200))
        transport.receive(push("m1", time = 100))
        assertEquals(listOf("m1", "m2"), repository.messages(CHANNEL).first().map { it.messageId })
    }

    @Test
    fun `send saves the message with the server's id and time, and the echo isn't shown twice`() = runTest {
        val repository = newRepository()
        val result = async { repository.send(CHANNEL, "  hello  ") }
        runCurrent()

        assertEquals("sendMessage", transport.typeOf(1))
        val payload = transport.payloadOf(1)
        assertEquals(CHANNEL, payload["channelId"]!!.jsonPrimitive.content)
        assertEquals("trimmed", "hello", payload["text"]!!.jsonPrimitive.content)

        reply(1, """{"messageId":"m9","timestamp":500}""")
        assertEquals(V2Result.Ok(SendMessageReply("m9", 500)), result.await())
        // The server also pushes our own copy; it has the same messageId.
        transport.receive(push("m9", sender = "1234", name = "asha", text = "hello", time = 500))

        assertEquals(
            listOf(ChatMessage("m9", "1234", "asha", "hello", 500, isMine = true)),
            repository.messages(CHANNEL).first(),
        )
    }

    @Test
    fun `each channel shows only its own messages`() = runTest {
        val repository = newRepository()
        transport.receive(push("m1"))
        transport.receive(push("m2").replace(CHANNEL, "c5"))
        assertEquals(listOf("m1"), repository.messages(CHANNEL).first().map { it.messageId })
        assertEquals(listOf("m2"), repository.messages("c5").first().map { it.messageId })
    }

    @Test
    fun `a failed send saves nothing`() = runTest {
        val repository = newRepository()
        val result = async { repository.send(CHANNEL, "hello") }
        runCurrent()
        transport.receive("""{"type":"error","requestId":"${transport.requestIdOf(1)}","code":"INTERNAL","message":"x"}""")
        assertTrue(result.await() is V2Result.Failed)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun `send before login is NotConnected`() = runTest {
        val repository = newRepository(loggedIn = false)
        assertEquals(V2Result.Failed(V2Error.NotConnected), repository.send(CHANNEL, "hello"))
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `the same message by FCM and WebSocket is stored once`() = runTest {
        val repository = newRepository()
        transport.receive(push("m1"))
        repository.saveFromFcm(
            mapOf(
                "type" to "message", "messageId" to "m1", "channelId" to CHANNEL, "senderId" to "77",
                "senderUsername" to "ravi", "text" to "hi", "timestamp" to "100",
            ),
        )
        assertEquals(1, dao.rows.value.size)
    }

    @Test
    fun `an FCM message while logged out is ignored`() = runTest {
        store = FakeStore(saved = null)
        val repository = newRepository(loggedIn = false)
        repository.saveFromFcm(
            mapOf(
                "type" to "message", "messageId" to "m1", "channelId" to CHANNEL, "senderId" to "77",
                "senderUsername" to "ravi", "text" to "hi", "timestamp" to "100",
            ),
        )
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun `logging out clears the messages`() = runTest {
        val repository = newRepository()
        transport.receive(push("m1"))
        val logout = async { session.logout() }
        runCurrent()
        reply(1, "{}")
        logout.await()
        assertTrue(dao.rows.value.isEmpty())
        assertTrue(repository.messages(CHANNEL).first().isEmpty())
    }

    @Test
    fun `FCM data is read as wire-format describes it`() {
        val data = mapOf(
            "type" to "message", "messageId" to "m1", "channelId" to CHANNEL, "senderId" to "77",
            "senderUsername" to "ravi", "text" to "hi", "timestamp" to "100",
        )
        assertEquals(MessageEntity("m1", CHANNEL, "77", "ravi", "hi", null, 100), messageFromFcmData(data))
        assertEquals("m0", messageFromFcmData(data + ("replyOf" to "m0"))?.replyOf)
        assertNull("other types", messageFromFcmData(data + ("type" to "zoneChanged")))
        assertNull("missing field", messageFromFcmData(data - "text"))
        assertNull("bad timestamp", messageFromFcmData(data + ("timestamp" to "soon")))
        assertNull("old v1 payload", messageFromFcmData(mapOf("user" to "x", "body" to "y", "distance" to "1.0")))
    }

    @Test
    fun `moderation pushes become lines in the chat`() = runTest {
        val repository = newRepository()
        transport.receive("""{"type":"memberMuted","payload":{"channelId":"$CHANNEL","userId":"77","username":"ravi",
            "mutedUntil":9000,"by":"vote"}}""")
        transport.receive("""{"type":"memberUnmuted","payload":{"channelId":"$CHANNEL","userId":"77","username":"ravi"}}""")
        transport.receive("""{"type":"memberLeft","payload":{"channelId":"$CHANNEL","userId":"8","username":"meena",
            "memberCount":2,"reason":"left"}}""")
        transport.receive("""{"type":"memberLeft","payload":{"channelId":"$CHANNEL","userId":"8","username":"meena",
            "memberCount":2,"reason":"removed"}}""")
        transport.receive("""{"type":"removedFromChannel","payload":{"channelId":"$CHANNEL"}}""")

        val lines = repository.messages(CHANNEL).first()
        assertEquals(
            listOf(MessageEntity.EVENT_VOTE_MUTED, MessageEntity.EVENT_UNMUTED, MessageEntity.EVENT_REMOVED, MessageEntity.EVENT_REMOVED),
            lines.map { it.event },
        )
        assertEquals(9000L, lines[0].eventUntil)
        assertEquals("ravi", lines[0].username)
        assertEquals(500L, lines[0].timestamp)
        assertTrue("the last line is about me", lines[3].isMine)
    }

    @Test
    fun `history asks for what's newer than the newest stored message and stores it once`() = runTest {
        val repository = newRepository()
        runCurrent()
        transport.receive(push("m1", time = 100))
        repository.saveEvent(CHANNEL, "77", "ravi", MessageEntity.EVENT_UNMUTED) // event lines don't count

        val loaded = async { repository.loadHistory(CHANNEL) }
        runCurrent()
        val i = transport.sent.indexOfLast { it.contains("\"channelHistory\"") }
        assertEquals("m1", transport.payloadOf(i)["after"]!!.jsonPrimitive.content)
        reply(i, """{"channelId":"$CHANNEL","messages":[
            {"messageId":"m1","channelId":"$CHANNEL","senderId":"77","senderUsername":"ravi","text":"hi","replyOf":null,"timestamp":100},
            {"messageId":"m2","channelId":"$CHANNEL","senderId":"77","senderUsername":"ravi","text":"missed","replyOf":null,"timestamp":200}]}""")
        assertTrue(loaded.await() is V2Result.Ok)
        assertEquals(listOf("m1", "m2"), dao.rows.value.filter { it.event == null }.map { it.messageId }.sorted())
    }

    @Test
    fun `history of an empty channel asks for everything`() = runTest {
        val repository = newRepository()
        runCurrent()
        val loaded = async { repository.loadHistory(CHANNEL) }
        runCurrent()
        val i = transport.sent.indexOfLast { it.contains("\"channelHistory\"") }
        assertEquals("null", transport.payloadOf(i)["after"].toString())
        reply(i, """{"channelId":"$CHANNEL","messages":[]}""")
        assertTrue(loaded.await() is V2Result.Ok)
    }

    // ---- Replies ----

    @Test
    fun `a reply is sent with replyOf and saved with the same quote the server makes`() = runTest {
        val repository = newRepository()
        transport.receive(push("m1", text = "x".repeat(120), time = 100))
        val original = repository.messages(CHANNEL).first().single()

        val result = async { repository.send(CHANNEL, "me too", replyTo = original) }
        runCurrent()
        val i = transport.sent.indexOfLast { it.contains("\"sendMessage\"") }
        assertEquals("m1", transport.payloadOf(i)["replyOf"]!!.jsonPrimitive.content)
        reply(i, """{"messageId":"m2","timestamp":200}""")
        assertTrue(result.await() is V2Result.Ok)

        val mine = repository.messages(CHANNEL).first().last()
        assertEquals("m1", mine.replyOf)
        assertEquals("ravi", mine.replyToUsername)
        assertEquals("77", mine.replyToSenderId)
        assertEquals("x".repeat(100) + "…", mine.replyToText)
    }

    @Test
    fun `a pushed reply keeps the server's quote, even without the original`() = runTest {
        val repository = newRepository()
        transport.receive("""{"type":"message","payload":{"messageId":"m2","channelId":"$CHANNEL","senderId":"88",
            "senderUsername":"meena","text":"count me in","replyOf":"m1",
            "replyTo":{"messageId":"m1","senderId":"77","senderUsername":"ravi","text":"cricket at 6?"},"timestamp":200}}""")
        val m = repository.messages(CHANNEL).first().single()
        assertEquals("m1", m.replyOf)
        assertEquals("ravi", m.replyToUsername)
        assertEquals("cricket at 6?", m.replyToText)
    }

    @Test
    fun `FCM data of a reply carries the quote`() {
        val m = messageFromFcmData(
            mapOf(
                "type" to "message", "messageId" to "m2", "channelId" to CHANNEL, "channelName" to "",
                "senderId" to "88", "senderUsername" to "meena", "text" to "count me in", "timestamp" to "200",
                "replyOf" to "m1", "replyToSenderId" to "77", "replyToSenderUsername" to "ravi", "replyToText" to "chai?",
            ),
        )!!
        assertEquals("m1", m.replyOf)
        assertEquals("ravi", m.replyToSenderUsername)
        assertEquals("chai?", m.replyToText)
    }

    @Test
    fun `quotes are cut at 100 characters, counting emoji as one`() {
        assertEquals("short", quoteOf("short"))
        assertEquals("x".repeat(100), quoteOf("x".repeat(100)))
        assertEquals("😀".repeat(100) + "…", quoteOf("😀".repeat(101)))
    }
}
