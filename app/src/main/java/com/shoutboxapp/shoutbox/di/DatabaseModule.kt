package com.shoutboxapp.shoutbox.di

import android.content.Context
import com.shoutboxapp.shoutbox.data.local.AppDatabase
import com.shoutboxapp.shoutbox.data.local.NameDao
import com.shoutboxapp.shoutbox.data.local.NotificationDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Tells Hilt how to create things it can't construct by itself.
 * Classes with an `@Inject constructor` (repositories, the socket, ...) need no entry here.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase = AppDatabase.build(context)

    @Provides
    fun provideNotificationDao(db: AppDatabase): NotificationDao = db.notificationDao()

    @Provides
    fun provideNameDao(db: AppDatabase): NameDao = db.nameDao()
}
