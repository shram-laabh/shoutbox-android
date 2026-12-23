package com.shoutboxapp.shoutbox.location

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The last known device location, shared by everything that sends it to the server
 * (v1 registration, v2 login).
 */
@Singleton
class LocationRepository @Inject constructor(
    private val provider: LocationProvider,
) {
    private val _latest = MutableStateFlow<LatLng?>(null)
    /** null until a location has been read (e.g. permission not granted yet). */
    val latest: StateFlow<LatLng?> = _latest.asStateFlow()

    /** Reads the location again. Returns false if it couldn't (usually: no permission). */
    suspend fun refresh(): Boolean {
        val location = provider.currentLocation() ?: return false
        _latest.value = location
        return true
    }
}
