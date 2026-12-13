package de.maass.zeiterfassung.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Permission checks and one-shot high-accuracy fixes. */
@Singleton
class LocationAccess @Inject constructor(@ApplicationContext private val context: Context) {

    private val client = LocationServices.getFusedLocationProviderClient(context)

    fun hasFineLocation(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    /** "Allow all the time" – required for geofences to fire while the app is closed. */
    fun hasBackgroundLocation(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** A fresh GPS fix, or null if none arrives within [timeoutMillis]. */
    @Suppress("MissingPermission") // callers check hasFineLocation()
    suspend fun currentLocation(timeoutMillis: Long = 15_000): Location? {
        if (!hasFineLocation()) return null
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(10_000)
            .setDurationMillis(timeoutMillis)
            .build()
        val cancel = CancellationTokenSource()
        return try {
            withTimeoutOrNull(timeoutMillis + 2_000) { client.getCurrentLocation(request, cancel.token).await() }
        } catch (e: Exception) {
            null
        } finally {
            cancel.cancel()
        }
    }

    /**
     * Best of several fixes, for setting the office position. Stops early once accuracy is good
     * enough; GPS often improves over the first seconds.
     */
    suspend fun bestLocation(attempts: Int = 4, goodEnoughMeters: Float = 15f): Location? {
        var best: Location? = null
        repeat(attempts) {
            val fix = currentLocation() ?: return@repeat
            if (best == null || fix.accuracy < best!!.accuracy) best = fix
            if (fix.accuracy <= goodEnoughMeters) return best
        }
        return best
    }
}
