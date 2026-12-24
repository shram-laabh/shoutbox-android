package com.shoutboxapp.shoutbox.di

import com.shoutboxapp.shoutbox.BuildConfig
import com.shoutboxapp.shoutbox.data.BlockRepository
import com.shoutboxapp.shoutbox.data.ChannelRepository
import com.shoutboxapp.shoutbox.data.ChatRepository
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.local.BlockedUserDao
import com.shoutboxapp.shoutbox.data.local.ChannelDao
import com.shoutboxapp.shoutbox.data.local.MessageDao
import com.shoutboxapp.shoutbox.data.remote.ShoutboxSocket
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/** The server connection (protocol v2, `BuildConfig.WS_V2_URL`) and what talks over it. */
@Module
@InstallIn(SingletonComponent::class)
object SocketModule {
    @Provides
    @Singleton
    fun provideSocket(): ShoutboxSocket = ShoutboxSocket(BuildConfig.WS_V2_URL)

    @Provides
    @Singleton
    fun provideV2Client(socket: ShoutboxSocket): V2Client =
        V2Client(socket, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides
    @Singleton
    fun provideChatRepository(client: V2Client, session: SessionManager, dao: MessageDao): ChatRepository =
        ChatRepository(client, session, dao, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Provides
    @Singleton
    fun provideChannelRepository(client: V2Client, session: SessionManager, dao: ChannelDao): ChannelRepository =
        ChannelRepository(client, session, dao, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    /** Not about the connection, but it needs the same kind of app-long scope (clears the list on logout). */
    @Provides
    @Singleton
    fun provideBlockRepository(session: SessionManager, dao: BlockedUserDao): BlockRepository =
        BlockRepository(session, dao, CoroutineScope(SupervisorJob() + Dispatchers.IO))
}
