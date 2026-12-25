package com.shoutboxapp.shoutbox.data.auth

import com.shoutboxapp.shoutbox.data.remote.FakeTransport
import com.shoutboxapp.shoutbox.data.remote.v2.ErrorCode
import com.shoutboxapp.shoutbox.data.remote.v2.SetUsernameReply
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.data.remote.v2.V2Error
import com.shoutboxapp.shoutbox.data.remote.v2.V2Result
import com.shoutboxapp.shoutbox.data.remote.v2.Zone
import com.shoutboxapp.shoutbox.location.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerTest {

    private val transport = FakeTransport(connected = false, opensOnConnect = true)
    private val store = FakeStore()
    private val firebase = FakeFirebase()
    private val location = MutableStateFlow<LatLng?>(LatLng(28.6, 77.2))
    private val fcmToken = MutableStateFlow<String?>("fcm-1")
    private val logged = mutableListOf<String>()

    private val savedSession = StoredSession(accessToken = "access-1", userId = "1234", username = "asha")

    /** What the device "reads" when the location is refreshed; null = keep the current one. */
    private var nextReading: LatLng? = null
    private var refreshes = 0

    private fun TestScope.newManager(): SessionManager {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val client = V2Client(transport, scope, replyTimeoutMs = 5_000, log = { logged += it })
        return SessionManager(
            client, store, firebase, location, fcmToken, scope,
            refreshLocation = { refreshes++; nextReading?.let { location.value = it } },
            waitMs = 15_000, log = { logged += it },
        )
    }

    // ---- Playing the server ----

    private suspend fun replyOk(index: Int, payload: String) {
        val type = transport.typeOf(index)
        transport.receive("""{"type":"$type.ok","requestId":"${transport.requestIdOf(index)}","payload":$payload}""")
    }

    private suspend fun replyError(index: Int, code: String) {
        transport.receive("""{"type":"error","requestId":"${transport.requestIdOf(index)}","code":"$code","message":"x"}""")
    }

    private fun loginReply(username: String? = "asha", accessToken: String? = null, zoneId: String = "z1"): String {
        val token = accessToken?.let { "\"accessToken\":\"$it\"," } ?: ""
        val name = username?.let { "\"$it\"" } ?: "null"
        return """{$token"accessTokenExpiresAt":1769000000000,"userId":"1234","username":$name,""" +
            """"zone":{"zoneId":"$zoneId","kind":"default","zoneName":null}}"""
    }

    private fun payloadField(index: Int, name: String) = transport.payloadOf(index)[name]?.jsonPrimitive?.content

    // ---- Tests ----

    @Test
    fun `nobody signed in - no connection is opened`() = runTest {
        val manager = newManager()
        manager.start()
        runCurrent()
        assertEquals(SessionState.SignedOut, manager.state.value)
        assertFalse(transport.wanted)
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `saved session - connects on start and sends tokenAuth`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        runCurrent()
        assertFalse("doesn't connect before start()", transport.wanted)

        manager.start()
        runCurrent()
        assertEquals("tokenAuth", transport.typeOf(0))
        assertEquals("access-1", payloadField(0, "accessToken"))
        assertEquals("28.6", payloadField(0, "lat"))
        assertEquals("77.2", payloadField(0, "lng"))
        assertEquals("fcm-1", payloadField(0, "fcmToken"))
        assertFalse(manager.isReady.value)

        replyOk(0, loginReply(username = "Asha"))
        assertTrue(manager.isReady.value)
        assertEquals(SessionState.SignedIn("1234", "Asha"), manager.state.value)
        assertEquals("server's username is saved", "Asha", store.saved?.username)
    }

    @Test
    fun `login waits for a location`() = runTest {
        store.saved = savedSession
        location.value = null
        val manager = newManager()
        manager.start()
        runCurrent()
        assertTrue(transport.sent.isEmpty())

        location.value = LatLng(1.0, 2.0)
        runCurrent()
        assertEquals("tokenAuth", transport.typeOf(0))
        assertEquals("1.0", payloadField(0, "lat"))
        assertFalse(manager.isReady.value)
    }

    @Test
    fun `TOKEN_INVALID - logs in again with a Firebase ID token on the same connection`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyError(0, "TOKEN_INVALID")
        runCurrent()

        assertEquals("userAuth", transport.typeOf(1))
        assertEquals("firebase-id-token", payloadField(1, "firebaseIdToken"))
        replyOk(1, loginReply(accessToken = "access-2"))
        assertTrue(manager.isReady.value)
        assertEquals("access-2", store.saved?.accessToken)
        assertTrue(transport.wanted)
    }

    @Test
    fun `TOKEN_INVALID and FIREBASE_TOKEN_INVALID - signs out and closes the connection`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyError(0, "TOKEN_INVALID")
        runCurrent()
        replyError(1, "FIREBASE_TOKEN_INVALID")
        runCurrent()

        assertEquals(SessionState.SignedOut, manager.state.value)
        assertNull(store.saved)
        assertTrue(firebase.signedOut)
        assertFalse(transport.wanted)
    }

    @Test
    fun `TOKEN_INVALID with nobody signed in to Firebase - signs out`() = runTest {
        store.saved = savedSession
        firebase.token = null
        val manager = newManager()
        manager.start()
        runCurrent()
        replyError(0, "TOKEN_INVALID")
        runCurrent()

        assertEquals(1, transport.sent.size)
        assertEquals(SessionState.SignedOut, manager.state.value)
        assertNull(store.saved)
    }

    @Test
    fun `server trouble is retried after a wait`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyError(0, "INTERNAL")
        runCurrent()
        assertEquals(1, transport.sent.size)

        advanceTimeBy(2_001)
        assertEquals("tokenAuth", transport.typeOf(1))
        replyOk(1, loginReply())
        assertTrue(manager.isReady.value)
    }

    @Test
    fun `an error that retrying can't fix is not retried`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyError(0, "BAD_REQUEST")
        advanceTimeBy(120_000)
        assertEquals(1, transport.sent.size)
        assertFalse(manager.isReady.value)
        assertEquals("stays signed in", SessionState.SignedIn("1234", "asha"), manager.state.value)
    }

    @Test
    fun `every new connection logs in again`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply())
        assertTrue(manager.isReady.value)

        transport.isConnected.value = false
        runCurrent()
        assertFalse(manager.isReady.value)

        transport.isConnected.value = true
        runCurrent()
        assertEquals("tokenAuth", transport.typeOf(1))
        replyOk(1, loginReply())
        assertTrue(manager.isReady.value)
    }

    @Test
    fun `the login reply's zone is kept`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        assertNull(manager.zone.value)
        replyOk(0, loginReply(zoneId = "873da1012ffffff"))
        assertEquals(Zone("873da1012ffffff", Zone.KIND_DEFAULT), manager.zone.value)
        assertEquals("873da1012ffffff.0", manager.zone.value?.defaultChannelId)
        assertEquals(LatLng(28.6, 77.2), manager.loginLocation.value)
    }

    @Test
    fun `a reconnect sends the same location, so the zone doesn't change`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply())

        location.value = LatLng(19.0, 72.8) // walked (or the GPS jumped) while the app is open
        transport.isConnected.value = false
        runCurrent()
        transport.isConnected.value = true
        runCurrent()
        assertEquals("tokenAuth", transport.typeOf(1))
        assertEquals("28.6", payloadField(1, "lat"))
        assertEquals("77.2", payloadField(1, "lng"))
    }

    @Test
    fun `coming back from the background sends a fresh location`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply())

        manager.stop()
        runCurrent()
        location.value = LatLng(19.0, 72.8)
        manager.start()
        runCurrent()
        assertEquals("tokenAuth", transport.typeOf(1))
        assertEquals("19.0", payloadField(1, "lat"))
        replyOk(1, loginReply(zoneId = "z2"))
        assertEquals("z2", manager.zone.value?.zoneId)
        assertEquals(LatLng(19.0, 72.8), manager.loginLocation.value)
    }

    @Test
    fun `the first login after start reads the location again, a reconnect doesn't`() = runTest {
        store.saved = savedSession
        nextReading = LatLng(19.0, 72.8) // moved while the app was in the background; not read yet
        val manager = newManager()
        manager.start()
        runCurrent()
        assertEquals(1, refreshes)
        assertEquals("19.0", payloadField(0, "lat"))
        replyOk(0, loginReply())

        transport.isConnected.value = false
        runCurrent()
        transport.isConnected.value = true
        runCurrent()
        assertEquals(1, refreshes)
    }

    @Test
    fun `stop closes the connection`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        manager.stop()
        runCurrent()
        assertFalse(transport.wanted)
    }

    @Test
    fun `first sign-in sends userAuth and saves the session`() = runTest {
        val manager = newManager()
        manager.start() // the app is open
        runCurrent()
        assertFalse("nobody signed in yet", transport.wanted)
        val result = async { manager.completeSignIn() }
        runCurrent()
        assertTrue("opens a connection for it", transport.wanted)
        assertEquals("userAuth", transport.typeOf(0))

        replyOk(0, loginReply(username = null, accessToken = "access-new"))
        assertEquals(SignInResult.Ok(SessionState.SignedIn("1234", null)), result.await())
        assertEquals(StoredSession("access-new", "1234", null), store.saved)
        assertTrue(manager.isReady.value)
        assertTrue("signed in now, so the connection stays open", transport.wanted)
    }

    @Test
    fun `first sign-in without a Firebase user`() = runTest {
        firebase.token = null
        val manager = newManager()
        assertEquals(SignInResult.NotSignedInToFirebase, manager.completeSignIn())
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `first sign-in when Firebase can't be reached`() = runTest {
        firebase.failWith = java.io.IOException("offline")
        val manager = newManager()
        assertEquals(SignInResult.FirebaseUnavailable, manager.completeSignIn())
    }

    @Test
    fun `first sign-in without a location gives up after the wait`() = runTest {
        location.value = null
        val manager = newManager()
        val result = async { manager.completeSignIn() }
        advanceTimeBy(15_001)
        assertEquals(SignInResult.NoLocation, result.await())
        assertFalse("closes the connection again", transport.wanted)
    }

    @Test
    fun `first sign-in with a bad Firebase token signs out of Firebase`() = runTest {
        val manager = newManager()
        val result = async { manager.completeSignIn() }
        runCurrent()
        replyError(0, "FIREBASE_TOKEN_INVALID")
        assertEquals(
            SignInResult.Failed(V2Error.Server(ErrorCode.FIREBASE_TOKEN_INVALID, "x")),
            result.await(),
        )
        assertTrue(firebase.signedOut)
        assertEquals(SessionState.SignedOut, manager.state.value)
    }

    @Test
    fun `a new FCM token is sent once while logged in`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply())
        runCurrent()
        assertEquals("the token sent with tokenAuth isn't sent again", 1, transport.sent.size)

        fcmToken.value = "fcm-2"
        runCurrent()
        assertEquals("updateFcmToken", transport.typeOf(1))
        assertEquals("fcm-2", payloadField(1, "fcmToken"))
        replyOk(1, "{}")

        transport.isConnected.value = false
        transport.isConnected.value = true
        runCurrent()
        assertEquals("tokenAuth", transport.typeOf(2))
        assertEquals("fcm-2", payloadField(2, "fcmToken"))
        replyOk(2, loginReply())
        runCurrent()
        assertEquals(3, transport.sent.size)
    }

    @Test
    fun `setUsername updates the session`() = runTest {
        store.saved = savedSession.copy(username = null)
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply(username = null))

        val result = async { manager.setUsername("chaiwala42") }
        runCurrent()
        assertEquals("setUsername", transport.typeOf(1))
        replyOk(1, """{"username":"chaiwala42"}""")
        assertEquals(V2Result.Ok(SetUsernameReply("chaiwala42")), result.await())
        assertEquals(SessionState.SignedIn("1234", "chaiwala42"), manager.state.value)
        assertEquals("chaiwala42", store.saved?.username)
    }

    @Test
    fun `setUsername before login is NotConnected`() = runTest {
        val manager = newManager()
        assertEquals(V2Result.Failed(V2Error.NotConnected), manager.setUsername("chaiwala42"))
    }

    @Test
    fun `logout tells the server, forgets the session and closes the connection`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply())

        val done = async { manager.logout() }
        runCurrent()
        assertEquals("logout", transport.typeOf(1))
        replyOk(1, "{}")
        done.await()

        assertEquals(SessionState.SignedOut, manager.state.value)
        assertNull(store.saved)
        assertTrue(firebase.signedOut)
        assertFalse(transport.wanted)
        assertNull(manager.zone.value)
        assertNull(manager.loginLocation.value)
    }

    @Test
    fun `deleteAccount signs out only once the server confirms`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        manager.start()
        runCurrent()
        replyOk(0, loginReply())

        val failed = async { manager.deleteAccount() }
        runCurrent()
        assertEquals("deleteAccount", transport.typeOf(1))
        replyError(1, "INTERNAL")
        assertTrue(failed.await() is V2Result.Failed)
        assertTrue(manager.state.value is SessionState.SignedIn)
        assertEquals(savedSession, store.saved)

        val done = async { manager.deleteAccount() }
        runCurrent()
        assertEquals("deleteAccount", transport.typeOf(2))
        replyOk(2, "{}")
        assertTrue(done.await() is V2Result.Ok)
        assertEquals(SessionState.SignedOut, manager.state.value)
        assertNull(store.saved)
        assertTrue(firebase.signedOut)
        assertFalse(transport.wanted)
    }

    @Test
    fun `deleteAccount needs the connection`() = runTest {
        store.saved = savedSession
        val manager = newManager()
        runCurrent() // not started: not connected

        assertEquals(V2Result.Failed(V2Error.NotConnected), manager.deleteAccount())
        assertEquals(savedSession, store.saved)
    }
}
