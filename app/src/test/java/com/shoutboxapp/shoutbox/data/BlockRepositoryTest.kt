package com.shoutboxapp.shoutbox.data

import com.shoutboxapp.shoutbox.data.auth.FakeFirebase
import com.shoutboxapp.shoutbox.data.auth.FakeStore
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.StoredSession
import com.shoutboxapp.shoutbox.data.local.BlockedUserDao
import com.shoutboxapp.shoutbox.data.local.BlockedUserEntity
import com.shoutboxapp.shoutbox.data.remote.FakeTransport
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.location.LatLng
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BlockRepositoryTest {

    /** Room stand-in, keyed by userId like the real table (blocking again replaces the row). */
    private class FakeBlockedDao : BlockedUserDao {
        val rows = MutableStateFlow<List<BlockedUserEntity>>(emptyList())
        override fun all(): Flow<List<BlockedUserEntity>> = rows.map { it.sortedBy { u -> u.username.lowercase() } }
        override suspend fun insert(user: BlockedUserEntity) {
            rows.value = rows.value.filterNot { it.userId == user.userId } + user
        }
        override suspend fun delete(userId: String) {
            rows.value = rows.value.filterNot { it.userId == userId }
        }
        override suspend fun deleteAll() {
            rows.value = emptyList()
        }
    }

    private val transport = FakeTransport(connected = false, opensOnConnect = true)
    private val dao = FakeBlockedDao()
    private lateinit var session: SessionManager

    private suspend fun TestScope.newRepository(): BlockRepository {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val client = V2Client(transport, scope, replyTimeoutMs = 5_000, log = {})
        session = SessionManager(
            client,
            FakeStore(StoredSession(accessToken = "access-1", userId = "1234", username = "asha")),
            FakeFirebase(), MutableStateFlow(LatLng(1.0, 2.0)), MutableStateFlow("fcm"), scope, log = {},
        )
        val repository = BlockRepository(session, dao, scope, now = { 42 })
        session.start()
        runCurrent()
        transport.receive(
            """{"type":"${transport.typeOf(0)}.ok","requestId":"${transport.requestIdOf(0)}","payload":
               {"accessTokenExpiresAt":1,"userId":"1234","username":"asha",
                "zone":{"zoneId":"873da1012ffffff","kind":"default","zoneName":null}}}""",
        )
        return repository
    }

    @Test
    fun `blocking adds the user, unblocking removes them`() = runTest {
        val repository = newRepository()
        assertTrue(repository.block("77", "ravi"))
        assertTrue(repository.block("88", "Bina"))
        assertEquals(listOf("Bina", "ravi"), repository.blocked.first().map { it.username })
        assertEquals(setOf("77", "88"), repository.blockedIds.first())
        assertEquals(42L, dao.rows.value.first { it.userId == "77" }.blockedAt)

        repository.unblock("77")
        assertEquals(setOf("88"), repository.blockedIds.first())
    }

    @Test
    fun `blocking someone twice keeps one entry`() = runTest {
        val repository = newRepository()
        repository.block("77", "ravi")
        repository.block("77", "ravi")
        assertEquals(1, repository.blocked.first().size)
    }

    @Test
    fun `I can't block myself`() = runTest {
        val repository = newRepository()
        assertFalse(repository.block("1234", "asha"))
        assertTrue(repository.blocked.first().isEmpty())
    }

    @Test
    fun `logging out clears the block list`() = runTest {
        val repository = newRepository()
        repository.block("77", "ravi")
        val logout = async { session.logout() }
        runCurrent()
        transport.receive("""{"type":"${transport.typeOf(1)}.ok","requestId":"${transport.requestIdOf(1)}","payload":{}}""")
        logout.await()
        assertTrue(repository.blocked.first().isEmpty())
    }
}
