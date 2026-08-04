package com.uvr.hqs_phone.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.service.DigitalTracker

class DigitalUsageBackfillWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            if (!UserPreferences.isExperimentActiveToday(applicationContext)) {
                Log.d(TAG, "Skipping digital usage backfill outside experiment period")
                return Result.success()
            }
            DigitalTracker(applicationContext).backfillRecentUsage()
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Digital usage backfill failed: ${e.message}", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "DigitalUsageBackfillWorker"
    }
}
