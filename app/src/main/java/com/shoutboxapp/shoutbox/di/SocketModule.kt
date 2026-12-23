package com.shoutboxapp.shoutbox.di

import com.shoutboxapp.shoutbox.BuildConfig
import com.shoutboxapp.shoutbox.data.remote.ShoutboxSocket
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Marks the socket for protocol v2 (`/v2/ws`), so Hilt can tell it from the v1 one. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class V2Socket

/**
 * The two server connections. Until login (M3) moves the app to v2, the app uses only the v1 socket;
 * the v2 one is created but never connected.
 */
@Module
@InstallIn(SingletonComponent::class)
object SocketModule {
    /** Protocol v1 (`/ws`), used by [com.shoutboxapp.shoutbox.data.ShoutRepository]. */
    @Provides
    @Singleton
    fun provideV1Socket(): ShoutboxSocket = ShoutboxSocket(BuildConfig.WS_URL)

    @Provides
    @Singleton
    @V2Socket
    fun provideV2Socket(): ShoutboxSocket = ShoutboxSocket(BuildConfig.WS_V2_URL)

    @Provides
    @Singleton
    fun provideV2Client(@V2Socket socket: ShoutboxSocket): V2Client =
        V2Client(socket, CoroutineScope(SupervisorJob() + Dispatchers.Default))
}
