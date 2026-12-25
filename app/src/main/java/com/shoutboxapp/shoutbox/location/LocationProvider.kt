package com.shoutboxapp.shoutbox.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class LatLng(val latitude: Double, val longitude: Double)

/**
 * Reads the device location. It never asks for permission itself; MainActivity does that,
 * because only an Activity can show the permission dialog.
 */
private const val CURRENT_FIX_TIMEOUT_MS = 4_000L

/** Where the phone is. [LocationProvider] is the real one; instrumented tests use a fixed place. */
interface LocationSource {
    fun hasPermission(): Boolean

    /** The current location, or null if permission is missing or no fix is available. */
    suspend fun currentLocation(): LatLng?
}

@Singleton
class LocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : LocationSource {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    override fun hasPermission(): Boolean =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) || isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)

    @SuppressLint("MissingPermission") // checked by hasPermission()
    override suspend fun currentLocation(): LatLng? {
        if (!hasPermission()) return null
        return try {
            // A current fix, since the zone depends on it (the last known location isn't updated unless an app is
            // asking for locations, so it can be from before the user moved). Falls back to the last known one.
            val location = withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MS) {
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                    .await()
            } ?: client.lastLocation.await()
            location?.let { LatLng(it.latitude, it.longitude) }
        } catch (e: Exception) {
            Log.w("LocationProvider", "Location lookup failed", e)
            null
        }
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
