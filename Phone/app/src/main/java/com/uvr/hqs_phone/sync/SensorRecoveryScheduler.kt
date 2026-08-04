package com.uvr.hqs_phone.sync

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object SensorRecoveryScheduler {
    private const val TAG = "SensorRecoveryScheduler"
    private const val PERIODIC_WORK_NAME = "sensor_recovery_periodic"
    private const val IMMEDIATE_WORK_NAME = "sensor_recovery_now"

    fun schedulePeriodicRecovery(context: Context) {
        val request = PeriodicWorkRequestBuilder<SensorRecoveryWorker>(
            15,
            TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        Log.d(TAG, "Sensor recovery periodic work scheduled")
    }

    fun enqueueImmediateRecovery(context: Context) {
        val request = OneTimeWorkRequestBuilder<SensorRecoveryWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.d(TAG, "Sensor recovery immediate work enqueued")
    }
}
