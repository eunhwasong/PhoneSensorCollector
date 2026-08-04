package com.uvr.hqs_phone.sync

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object DigitalUsageScheduler {
    private const val TAG = "DigitalUsageScheduler"
    private const val PERIODIC_WORK_NAME = "digital_usage_backfill_periodic"
    private const val IMMEDIATE_WORK_NAME = "digital_usage_backfill_now"

    fun schedulePeriodicBackfill(context: Context) {
        val request = PeriodicWorkRequestBuilder<DigitalUsageBackfillWorker>(
            15,
            TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        Log.d(TAG, "Digital usage periodic backfill scheduled")
    }

    fun enqueueImmediateBackfill(context: Context) {
        val request = OneTimeWorkRequestBuilder<DigitalUsageBackfillWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.d(TAG, "Digital usage immediate backfill enqueued")
    }
}
