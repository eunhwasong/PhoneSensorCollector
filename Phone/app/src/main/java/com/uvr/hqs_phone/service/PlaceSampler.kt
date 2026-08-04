package com.uvr.hqs_phone.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.uvr.hqs_phone.data.db.LifelogDatabase
import com.uvr.hqs_phone.data.db.PlaceSampleEntity
import com.uvr.hqs_phone.privacy.PlaceClassifier
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object PlaceSampler {
    private const val TAG = "PlaceSampler"

    suspend fun sampleAndStore(
        context: Context,
        reasonPrefix: String = ""
    ) = withContext(Dispatchers.IO) {
        val sample = sample(context.applicationContext, reasonPrefix)
        LifelogDatabase.getDatabase(context).placeSampleDao().insert(sample)
        Log.d(TAG, "Place sample stored: ${sample.placeLabel}, reason=${sample.reason}")
    }

    private suspend fun sample(context: Context, reasonPrefix: String): PlaceSampleEntity {
        val timestamp = System.currentTimeMillis()
        val date = KstTimeUtils.epochToKstDate(timestamp)

        if (!hasLocationPermission(context)) {
            return unavailable(date, timestamp, withReasonPrefix(reasonPrefix, "missing_location_permission"))
        }

        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val location = client.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                CancellationTokenSource().token
            ).await() ?: return unavailable(date, timestamp, withReasonPrefix(reasonPrefix, "location_null"))

            val classification = PlaceClassifier.classify(context, location, timestamp)
            PlaceSampleEntity(
                date = date,
                timestamp = timestamp,
                placeLabel = classification.label,
                locationAvailable = true,
                accuracyMeters = location.accuracy,
                reason = withReasonPrefix(reasonPrefix, classification.reason)
            )
        } catch (e: SecurityException) {
            unavailable(date, timestamp, withReasonPrefix(reasonPrefix, "security_exception"))
        } catch (e: Exception) {
            Log.e(TAG, "Place sample error: ${e.message}", e)
            unavailable(date, timestamp, withReasonPrefix(reasonPrefix, "location_error"))
        }
    }

    private fun unavailable(date: String, timestamp: Long, reason: String): PlaceSampleEntity =
        PlaceSampleEntity(
            date = date,
            timestamp = timestamp,
            placeLabel = "unknown",
            locationAvailable = false,
            accuracyMeters = -1f,
            reason = reason
        )

    private fun withReasonPrefix(prefix: String, reason: String): String =
        if (prefix.isBlank()) reason else "$prefix;$reason"

    private fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val background = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        return (fine || coarse) && background
    }
}
