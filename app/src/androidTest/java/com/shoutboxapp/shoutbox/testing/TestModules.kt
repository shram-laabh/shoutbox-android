package com.shoutboxapp.shoutbox.testing

import android.app.Activity
import android.content.Context
import androidx.room.Room
import com.shoutboxapp.shoutbox.data.BlockRepository
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.auth.FirebaseIdTokens
import com.shoutboxapp.shoutbox.data.auth.PhoneAuth
import com.shoutboxapp.shoutbox.data.auth.PhoneAuthEvent
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionStore
import com.shoutboxapp.shoutbox.data.auth.StoredSession
import com.shoutboxapp.shoutbox.data.local.AppDatabase
import com.shoutboxapp.shoutbox.data.local.BlockedUserDao
import com.shoutboxapp.shoutbox.data.local.ChannelDao
import com.shoutboxapp.shoutbox.data.local.MessageDao
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.di.AuthBindings
import com.shoutboxapp.shoutbox.di.DatabaseModule
import com.shoutboxapp.shoutbox.di.LocationModule
import com.shoutboxapp.shoutbox.di.SocketModule
import com.shoutboxapp.shoutbox.location.LatLng
import com.shoutboxapp.shoutbox.location.LocationSource
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Singleton

/** What a test sets up before the app starts (before `hiltRule.inject()`): the saved login, if any. */
object TestSetup {
    @Volatile var storedSession: StoredSession? = null
}

/** The server: [FakeServer] instead of the WebSocket; the rest as in SocketModule. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SocketModule::class])
object FakeSocketModule {
    @Provides @Singleton
    fun server(): FakeServer = FakeServer()

    @Provides @Singleton
    fun client(server: FakeServer): V2Client = V2Client(server, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides @Singleton
    fun chat(client: V2Client, session: SessionManager, dao: MessageDao) =
        ChatRepository(client, session, dao, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Provides @Singleton
    fun channels(client: V2Client, session: SessionManager, dao: ChannelDao) =
        ChannelRepository(client, session, dao, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Provides @Singleton
    fun blocks(session: SessionManager, dao: BlockedUserDao) =
        BlockRepository(session, dao, CoroutineScope(SupervisorJob() + Dispatchers.IO))
}

/** A fresh in-memory database for every test. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object InMemoryDatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

    @Provides fun messages(db: AppDatabase): MessageDao = db.messageDao()
    @Provides fun channels(db: AppDatabase): ChannelDao = db.channelDao()
    @Provides fun blocked(db: AppDatabase): BlockedUserDao = db.blockedUserDao()
}

/** Firebase sign-in that always works (any code), and a saved login from [TestSetup]. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AuthBindings::class])
object FakeAuthModule {
    @Provides @Singleton
    fun store(): SessionStore = object : SessionStore {
        private var saved = TestSetup.storedSession
        override suspend fun read() = saved
        override suspend fun save(session: StoredSession) { saved = session }
        override suspend fun clear() { saved = null }
    }

    @Provides @Singleton
    fun idTokens(): FirebaseIdTokens = object : FirebaseIdTokens {
        override var isSignedIn = false
        override suspend fun idToken() = "firebase-test-token".also { isSignedIn = true }
        override fun signOut() { isSignedIn = false }
    }

    @Provides @Singleton
    fun phoneAuth(): PhoneAuth = object : PhoneAuth {
        override fun sendCode(activity: Activity, phoneNumber: String, resend: Boolean): Flow<PhoneAuthEvent> =
            flowOf(PhoneAuthEvent.CodeSent)
        override suspend fun verifyCode(code: String) = PhoneAuthEvent.SignedIn
    }
}

/** Always in Delhi, permission granted (no permission dialog during tests). */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [LocationModule::class])
object FixedLocationModule {
    @Provides
    fun location(): LocationSource = object : LocationSource {
        override fun hasPermission() = true
        override suspend fun currentLocation() = LatLng(28.6139, 77.2090)
    }
}
