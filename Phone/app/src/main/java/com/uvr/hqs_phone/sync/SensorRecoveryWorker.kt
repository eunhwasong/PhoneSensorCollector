package com.uvr.hqs_phone.sync

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.service.ActivityTrackingDiagnostics
import com.uvr.hqs_phone.service.DataCollectionService
import com.uvr.hqs_phone.service.PhysicalTracker
import com.uvr.hqs_phone.service.SocialCallTracker
import com.uvr.hqs_phone.service.StepEvidenceTracker

class SensorRecoveryWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            PhoneSyncScheduler.scheduleNextDailySync(context)
            BleScanScheduler.scheduleNextBleScan(context)
            PlaceSampleScheduler.scheduleNextPlaceSample(context)
            DigitalUsageScheduler.schedulePeriodicBackfill(context)

            if (!UserPreferences.isExperimentActiveToday(context)) {
                CollectionResumeScheduler.scheduleNextResume(context)
                ActivityTrackingDiagnostics.record(context, "sensor_recovery_skipped_outside_experiment_period", "schedulers refreshed only")
                return Result.success()
            }

            CollectionResumeScheduler.cancel(context)
            StepEvidenceTracker.register(context)
            PhysicalTracker(context).register()
            SocialCallTracker(context).backfillRecentCalls()

            tryStartCollectionService(context)
            ActivityTrackingDiagnostics.record(context, "sensor_recovery_success", "schedulers and trackers refreshed")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Sensor recovery failed: ${e.message}", e)
            ActivityTrackingDiagnostics.record(
                context,
                "sensor_recovery_failed",
                e.localizedMessage ?: e.javaClass.simpleName,
                e
            )
            Result.retry()
        }
    }

    private fun tryStartCollectionService(context: Context) {
        try {
            val intent = Intent(context, DataCollectionService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            ActivityTrackingDiagnostics.record(context, "recovery_service_start_requested", "DataCollectionService start requested")
        } catch (e: Exception) {
            Log.w(TAG, "Could not start DataCollectionService during recovery: ${e.message}")
            ActivityTrackingDiagnostics.record(
                context,
                "recovery_service_start_failed",
                e.localizedMessage ?: e.javaClass.simpleName,
                e
            )
        }
    }

    companion object {
        private const val TAG = "SensorRecoveryWorker"
    }
}
