package com.uvr.hqs_phone.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.data.db.LifelogDatabase
import com.uvr.hqs_phone.data.db.PlaceSampleEntity
import com.uvr.hqs_phone.service.PlaceSampler
import com.uvr.hqs_phone.util.KstTimeUtils

class PlaceSampleWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            if (!UserPreferences.isExperimentActiveToday(applicationContext)) {
                Log.d(TAG, "Skipping place sample outside experiment period")
                return Result.success()
            }
            val scheduledAtMillis = inputData.getLong(KEY_SCHEDULED_AT_MS, -1L)
            if (scheduledAtMillis <= 0L) {
                Log.w(TAG, "Skipping place sample work without scheduled timestamp")
                return Result.success()
            }
            val delayMs = System.currentTimeMillis() - scheduledAtMillis
            val reasonPrefix = if (delayMs > MAX_ALLOWED_LATENESS_MS) {
                "delayed_execution;scheduled_at=${KstTimeUtils.formatEpochToCsv(scheduledAtMillis)};delay_ms=$delayMs"
            } else {
                ""
            }
            PlaceSampler.sampleAndStore(applicationContext, reasonPrefix)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Place sample worker failed: ${e.message}", e)
            recordWorkerFailure(e)
            Result.success()
        }
    }

    private suspend fun recordWorkerFailure(e: Exception) {
        val timestamp = System.currentTimeMillis()
        LifelogDatabase.getDatabase(applicationContext).placeSampleDao().insert(
            PlaceSampleEntity(
                date = KstTimeUtils.epochToKstDate(timestamp),
                timestamp = timestamp,
                placeLabel = "unknown",
                locationAvailable = false,
                accuracyMeters = -1f,
                reason = "worker_exception;${e.javaClass.simpleName};${e.localizedMessage.orEmpty()}"
            )
        )
    }

    companion object {
        const val KEY_SCHEDULED_AT_MS = "scheduled_at_ms"
        private const val TAG = "PlaceSampleWorker"
        private const val MAX_ALLOWED_LATENESS_MS = 10 * 60 * 1000L
    }
}
