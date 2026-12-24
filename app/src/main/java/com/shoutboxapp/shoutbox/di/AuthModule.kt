package com.shoutboxapp.shoutbox.di

import com.shoutboxapp.shoutbox.data.FcmTokenRepository
import com.shoutboxapp.shoutbox.data.auth.DataStoreSessionStore
import com.shoutboxapp.shoutbox.data.auth.FirebaseAuthIdTokens
import com.shoutboxapp.shoutbox.data.auth.FirebaseIdTokens
import com.shoutboxapp.shoutbox.data.auth.FirebasePhoneAuth
import com.shoutboxapp.shoutbox.data.auth.PhoneAuth
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.SessionStore
import com.shoutboxapp.shoutbox.data.remote.v2.V2Client
import com.shoutboxapp.shoutbox.location.LocationRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/** Login: Firebase phone sign-in, then protocol v2 `userAuth` / `tokenAuth` ([SessionManager]). */
@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindings {
    // "When something asks for the interface, give it this class."
    @Binds
    abstract fun sessionStore(impl: DataStoreSessionStore): SessionStore

    @Binds
    abstract fun firebaseIdTokens(impl: FirebaseAuthIdTokens): FirebaseIdTokens

    @Binds
    abstract fun phoneAuth(impl: FirebasePhoneAuth): PhoneAuth
}

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {
    @Provides
    @Singleton
    fun provideSessionManager(
        client: V2Client,
        store: SessionStore,
        firebase: FirebaseIdTokens,
        locations: LocationRepository,
        fcmTokens: FcmTokenRepository,
    ): SessionManager = SessionManager(
        client = client,
        store = store,
        firebase = firebase,
        location = locations.latest,
        fcmToken = fcmTokens.token,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        refreshLocation = { locations.refresh() },
    )
}
