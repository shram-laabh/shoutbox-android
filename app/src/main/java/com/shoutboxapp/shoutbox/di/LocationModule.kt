package com.shoutboxapp.shoutbox.di

import com.shoutboxapp.shoutbox.location.LocationProvider
import com.shoutboxapp.shoutbox.location.LocationSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The phone's location: [LocationProvider] (instrumented tests replace this module with a fixed place). */
@Module
@InstallIn(SingletonComponent::class)
abstract class LocationModule {
    @Binds
    abstract fun locationSource(impl: LocationProvider): LocationSource
}
