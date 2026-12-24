package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.auth.FakeFirebase
import com.shoutboxapp.shoutbox.data.auth.FakeStore
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.StoredSession
import com.shoutboxapp.shoutbox.data.local.ChannelDao
import com.shoutboxapp.shoutbox.data.local.ChannelEntity
import com.shoutboxapp.shoutbox.data.local.ZoneEntity
import com.shoutboxapp.shoutbox.data.remote.FakeTransport
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.location.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ZONE = "873da1012ffffff"
private const val DEFAULT = "$ZONE.0"

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelRepositoryTest {

    /** Room stand-in. replaceZone and deleteAll are the real ones (default methods of the interface). */
    private class FakeChannelDao : ChannelDao {
        val zones = MutableStateFlow<Map<String, ZoneEntity>>(emptyMap())
        val channels = MutableStateFlow<Map<String, ChannelEntity>>(emptyMap())
        val withMessages = mutableSetOf<String>()

        override suspend fun upsertZone(zone: ZoneEntity) {
            zones.value += zone.zoneId to zone
        }
        override suspend fun upsertChannels(channels: List<ChannelEntity>) {
            this.channels.value += channels.associateBy { it.channelId }
        }
        override fun zones(): Flow<List<ZoneEntity>> = zones.map { it.values.sortedByDescending(ZoneEntity::lastSeenAt) }
        override fun channelsOf(zoneId: String): Flow<List<ChannelEntity>> =
            channels.map { all -> all.values.filter { it.zoneId == zoneId } }
        override fun zone(zoneId: String) = zones.map { it[zoneId] }
        override fun channelsWithMessages() = channels.map { all -> all.values.filter { it.channelId in withMessages } }
        override suspend fun channel(channelId: String) = channels.value[channelId]
        override fun channelFlow(channelId: String) = channels.map { it[channelId] }
        override suspend fun channelsOfNow(zoneId: String) = channels.value.values.filter { it.zoneId == zoneId }
        override suspend fun deleteChannels(channelIds: List<String>) {
            channels.value -= channelIds.toSet()
        }
        private fun change(id: String, f: (ChannelEntity) -> ChannelEntity) {
            channels.value[id]?.let { channels.value += id to f(it) }
        }
        override suspend fun markRemoved(channelId: String, reason: String) =
            change(channelId) { it.copy(removed = reason, joined = false) }
        override suspend fun setMemberCount(channelId: String, count: Int) = change(channelId) { it.copy(memberCount = count) }
        override suspend fun setJoined(channelId: String, joined: Boolean) =
            change(channelId) { it.copy(joined = joined, notifications = joined) }
        override suspend fun setNotifications(channelId: String, on: Boolean) =
            change(channelId) { it.copy(notifications = on) }
        override suspend fun setMutedUntil(channelId: String, until: Long?) = change(channelId) { it.copy(mutedUntil = until) }
        override suspend fun markRemovedFromChannel(channelId: String) = change(channelId) {
            it.copy(removedFromChannel = true, joined = false, notifications = false, mutedUntil = null,
                memberCount = maxOf(it.memberCount - 1, 0))
        }
        override suspend fun setDefaultNotifications(on: Boolean) {
            channels.value = channels.value.mapValues { (_, c) -> if (c.kind == "default") c.copy(notifications = on) else c }
        }
        override suspend fun becameCreator(channelId: String, username: String?) =
            change(channelId) { it.copy(isCreator = true, creatorPromoted = true, creatorUsername = username) }
        override suspend fun hasMessages(channelId: String) = channelId in withMessages
        override suspend fun deleteAllChannels() {
            channels.value = emptyMap()
        }
        override suspend fun deleteAllZones() {
            zones.value = emptyMap()
        }
    }

    private val transport = FakeTransport(connected = false, opensOnConnect = true)
    private val dao = FakeChannelDao()
    private val store = FakeStore(StoredSession(accessToken = "access-1", userId = "1234", username = "asha"))
    private lateinit var session: SessionManager

    /** A repository logged in to [ZONE]; the `listChannels` request it sends next is request 1. */
    private suspend fun TestScope.newRepository(): ChannelRepository {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val client = V2Client(transport, scope, replyTimeoutMs = 5_000, log = {})
        session = SessionManager(
            client, store, FakeFirebase(), MutableStateFlow(LatLng(28.6, 77.2)), MutableStateFlow("fcm"), scope, log = {},
        )
        val repository = ChannelRepository(client, session, dao, scope, clock = { 1000 }, log = {})
        session.start()
        runCurrent()
        reply(0, """{"accessTokenExpiresAt":1,"userId":"1234","username":"asha",
            "zone":{"zoneId":"$ZONE","kind":"default","zoneName":null}}""")
        return repository
    }

    private suspend fun reply(index: Int, payload: String) = transport.receive(
        """{"type":"${transport.typeOf(index)}.ok","requestId":"${transport.requestIdOf(index)}","payload":$payload}""",
    )

    private fun channel(id: String, name: String? = "Cricket", joined: Boolean = false, kind: String = "custom") =
        """{"channelId":"$id","kind":"$kind","name":${name?.let { "\"$it\"" }},"memberCount":3,"joined":$joined,
           "isCreator":false,"creatorUsername":"ravi","creatorPromoted":false,"notifications":$joined,
           "createdAt":${if (kind == "custom") 500 else null},"lastMessageAt":null}"""

    private val defaultChannel = channel(DEFAULT, name = null, joined = true, kind = "default")

    private suspend fun replyList(vararg channels: String) = reply(
        transport.sent.indexOfLast { it.contains("\"listChannels\"") },
        """{"zone":{"zoneId":"$ZONE","kind":"default","zoneName":null},"channels":[${channels.joinToString(",")}]}""",
    )

    @Test
    fun `after login the channel list is fetched with the login location and stored`() = runTest {
        newRepository()
        runCurrent()
        assertEquals("listChannels", transport.typeOf(1))
        assertEquals("28.6", transport.payloadOf(1)["lat"]!!.jsonPrimitive.content)
        replyList(defaultChannel, channel("c1"))

        assertEquals(ZoneEntity(ZONE, "default", null, lastSeenAt = 1000), dao.zones.value[ZONE])
        assertEquals(setOf(DEFAULT, "c1"), dao.channels.value.keys)
        assertEquals(ZONE, dao.channels.value["c1"]!!.zoneId)
        assertNull(dao.channels.value[DEFAULT]!!.createdAt)
    }

    @Test
    fun `channels gone from a new list are dropped, or kept as removed if they have messages`() = runTest {
        newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1"), channel("c2", joined = true))
        dao.withMessages += "c2"

        // The app comes back later; both expired meanwhile.
        session.stop()
        runCurrent()
        session.start()
        runCurrent()
        reply(2, """{"accessTokenExpiresAt":1,"userId":"1234","username":"asha",
            "zone":{"zoneId":"$ZONE","kind":"default","zoneName":null}}""")
        runCurrent()
        assertEquals("listChannels", transport.typeOf(3))
        reply(3, """{"zone":{"zoneId":"$ZONE","kind":"default","zoneName":null},"channels":[$defaultChannel]}""")

        assertNull(dao.channels.value["c1"])
        assertEquals(ChannelEntity.REMOVED_GONE, dao.channels.value["c2"]!!.removed)
    }

    @Test
    fun `pushes keep the list current`() = runTest {
        newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1", joined = true), channel("c2"))

        transport.receive("""{"type":"channelCreated","payload":{"channel":${channel("c3", name = "Chai")}}}""")
        assertEquals("Chai", dao.channels.value["c3"]!!.name)

        transport.receive("""{"type":"memberJoined","payload":{"channelId":"c1","userId":"9","username":"x","memberCount":4}}""")
        assertEquals(4, dao.channels.value["c1"]!!.memberCount)
        transport.receive("""{"type":"memberLeft","payload":{"channelId":"c1","userId":"9","username":"x","memberCount":3}}""")
        assertEquals(3, dao.channels.value["c1"]!!.memberCount)

        transport.receive("""{"type":"creatorChanged","payload":{"channelId":"c1"}}""")
        val c1 = dao.channels.value["c1"]!!
        assertTrue(c1.isCreator)
        assertTrue(c1.creatorPromoted)
        assertEquals("asha", c1.creatorUsername)

        // A joined channel stays, marked; one never joined just disappears.
        transport.receive("""{"type":"channelRemoved","payload":{"channelId":"c1","reason":"expired"}}""")
        assertEquals(ChannelEntity.REMOVED_EXPIRED, dao.channels.value["c1"]!!.removed)
        assertFalse(dao.channels.value["c1"]!!.joined)
        transport.receive("""{"type":"channelRemoved","payload":{"channelId":"c2","reason":"deleted"}}""")
        assertNull(dao.channels.value["c2"])
    }

    @Test
    fun `create, join, leave, delete and notifications update the stored channel`() = runTest {
        val repository = newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1"))

        val created = async { repository.create("  Chai  ") }
        runCurrent()
        assertEquals("createChannel", transport.typeOf(2))
        assertEquals("trimmed", "Chai", transport.payloadOf(2)["name"]!!.jsonPrimitive.content)
        reply(2, """{"channel":${channel("c5", name = "Chai", joined = true)}}""")
        assertTrue(created.await() is V2Result.Ok)
        assertTrue(dao.channels.value["c5"]!!.joined)

        val joined = async { repository.join("c1") }
        runCurrent()
        reply(3, """{"channel":${channel("c1", joined = true)}}""")
        assertTrue(joined.await() is V2Result.Ok)
        assertTrue(dao.channels.value["c1"]!!.joined)

        val muted = async { repository.setNotifications("c1", false) }
        runCurrent()
        assertEquals("false", transport.payloadOf(4)["enabled"]!!.jsonPrimitive.content)
        reply(4, "{}")
        muted.await()
        assertFalse(dao.channels.value["c1"]!!.notifications)

        val left = async { repository.leave("c1") }
        runCurrent()
        reply(5, "{}")
        runCurrent()
        assertFalse(dao.channels.value["c1"]!!.joined)
        assertEquals("one fewer", 2, dao.channels.value["c1"]!!.memberCount)
        assertEquals("the list is fetched again (who is creator now)", "listChannels", transport.typeOf(6))
        replyList(defaultChannel, channel("c1"), channel("c5", name = "Chai", joined = true))
        left.await()

        val deleted = async { repository.delete("c5") }
        runCurrent()
        reply(7, "{}")
        deleted.await()
        assertEquals(ChannelEntity.REMOVED_DELETED, dao.channels.value["c5"]!!.removed)
    }

    @Test
    fun `the last member leaving deletes the channel, without a push to them`() = runTest {
        val repository = newRepository()
        runCurrent()
        val alone = channel("c5", joined = true).replace("\"memberCount\":3", "\"memberCount\":1")
        replyList(defaultChannel, alone)
        val left = async { repository.leave("c5") }
        runCurrent()
        reply(2, "{}")
        left.await()
        assertEquals(ChannelEntity.REMOVED_DELETED, dao.channels.value["c5"]!!.removed)
        assertEquals("no list fetch needed", 3, transport.sent.size)
    }

    @Test
    fun `the default channel's notification switch is one for every area`() = runTest {
        val repository = newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1", joined = true))
        dao.upsertChannels(listOf(dao.channels.value[DEFAULT]!!.copy(channelId = "872a1072bffffff.0", zoneId = "872a1072bffffff")))

        val off = async { repository.setNotifications(DEFAULT, false) }
        runCurrent()
        reply(2, "{}")
        off.await()
        assertFalse(dao.channels.value[DEFAULT]!!.notifications)
        assertFalse("an earlier area's default channel too", dao.channels.value["872a1072bffffff.0"]!!.notifications)
        assertTrue("custom channels keep theirs", dao.channels.value["c1"]!!.notifications)
    }

    @Test
    fun `a failed action changes nothing`() = runTest {
        val repository = newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1"))
        val joined = async { repository.join("c1") }
        runCurrent()
        transport.receive("""{"type":"error","requestId":"${transport.requestIdOf(2)}","code":"CHANNEL_NOT_FOUND","message":"x"}""")
        assertTrue(joined.await() is V2Result.Failed)
        assertFalse(dao.channels.value["c1"]!!.joined)
    }

    @Test
    fun `actions while not logged in are NotConnected`() = runTest {
        val repository = newRepository()
        transport.isConnected.value = false
        runCurrent()
        assertEquals(V2Result.Failed(V2Error.NotConnected), repository.join("c1"))
    }

    @Test
    fun `logging out clears zones and channels`() = runTest {
        newRepository()
        runCurrent()
        replyList(defaultChannel)
        val logout = async { session.logout() }
        runCurrent()
        reply(2, "{}")
        logout.await()
        assertTrue(dao.zones.value.isEmpty())
        assertTrue(dao.channels.value.isEmpty())
    }

    @Test
    fun `my mute and removal are stored on the channel, others' mutes aren't`() = runTest {
        newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1", joined = true))

        transport.receive("""{"type":"memberMuted","payload":{"channelId":"c1","userId":"9","username":"x",
            "mutedUntil":5000,"by":"creator"}}""")
        assertNull(dao.channels.value["c1"]!!.mutedUntil)
        transport.receive("""{"type":"memberMuted","payload":{"channelId":"$DEFAULT","userId":"1234","username":"asha",
            "mutedUntil":5000,"by":"vote"}}""")
        assertEquals(5000L, dao.channels.value[DEFAULT]!!.mutedUntil)
        transport.receive("""{"type":"memberUnmuted","payload":{"channelId":"$DEFAULT","userId":"1234","username":"asha"}}""")
        assertNull(dao.channels.value[DEFAULT]!!.mutedUntil)

        transport.receive("""{"type":"removedFromChannel","payload":{"channelId":"c1"}}""")
        val c1 = dao.channels.value["c1"]!!
        assertTrue(c1.removedFromChannel)
        assertFalse(c1.joined)
        assertEquals(2, c1.memberCount)
    }

    @Test
    fun `a listed channel carries my mute and removal`() = runTest {
        newRepository()
        runCurrent()
        replyList(defaultChannel.dropLast(1) + ""","mutedUntil":7000}""", channel("c1").dropLast(1) + ""","removedFromChannel":true}""")
        assertEquals(7000L, dao.channels.value[DEFAULT]!!.mutedUntil)
        assertTrue(dao.channels.value["c1"]!!.removedFromChannel)
    }

    @Test
    fun `moderation requests, and a removal lowers the count`() = runTest {
        val repository = newRepository()
        runCurrent()
        replyList(defaultChannel, channel("c1", joined = true))

        val muted = async { repository.mute("c1", "9") }
        runCurrent()
        assertEquals("muteMember", transport.typeOf(2))
        assertEquals("9", transport.payloadOf(2)["userId"]!!.jsonPrimitive.content)
        reply(2, """{"mutedUntil":5000}""")
        assertEquals(5000L, (muted.await() as V2Result.Ok).value.mutedUntil)

        val removed = async { repository.removeMember("c1", "9") }
        runCurrent()
        assertEquals("removeMember", transport.typeOf(3))
        reply(3, "{}")
        assertTrue(removed.await() is V2Result.Ok)
        assertEquals(2, dao.channels.value["c1"]!!.memberCount)

        val voted = async { repository.voteMute(DEFAULT, "9") }
        runCurrent()
        assertEquals("voteMute", transport.typeOf(4))
        assertEquals(DEFAULT, transport.payloadOf(4)["channelId"]!!.jsonPrimitive.content)
        reply(4, "{}")
        assertTrue(voted.await() is V2Result.Ok)
    }
}
