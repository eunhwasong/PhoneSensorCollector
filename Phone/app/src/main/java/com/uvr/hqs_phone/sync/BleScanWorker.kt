package com.uvr.hqs_phone.sync

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.core.app.NotificationCompat
import com.uvr.hqs_phone.HQSApplication
import com.uvr.hqs_phone.MainActivity
import com.uvr.hqs_phone.R
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.service.ActivityTrackingDiagnostics
import com.uvr.hqs_phone.service.BleProximityScanner
import com.uvr.hqs_phone.util.KstTimeUtils

class BleScanWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            if (!UserPreferences.isExperimentActiveToday(applicationContext)) {
                Log.d(TAG, "Skipping BLE scan outside experiment period")
                return Result.success()
            }
            val scheduledAtMillis = inputData.getLong(KEY_SCHEDULED_AT_MS, -1L)
            if (scheduledAtMillis <= 0L) {
                Log.w(TAG, "Skipping BLE scan work without scheduled timestamp")
                return Result.success()
            }
            val delayMs = System.currentTimeMillis() - scheduledAtMillis
            val failureReasonPrefix = if (delayMs > MAX_ALLOWED_LATENESS_MS) {
                "delayed_execution;scheduled_at=${KstTimeUtils.formatEpochToCsv(scheduledAtMillis)};delay_ms=$delayMs"
            } else {
                ""
            }
            try {
                setForeground(createForegroundInfo())
                ActivityTrackingDiagnostics.record(
                    applicationContext,
                    "ble_foreground_started",
                    "BLE worker promoted to foreground"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not promote BLE worker to foreground; recording scan result anyway", e)
                ActivityTrackingDiagnostics.record(
                    applicationContext,
                    "ble_foreground_denied",
                    e.localizedMessage ?: e.javaClass.simpleName,
                    e
                )
            }
            BleProximityScanner.scanAndStore(applicationContext, failureReasonPrefix)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "BLE scan worker failed: ${e.message}", e)
            BleProximityScanner.storeFailure(
                applicationContext,
                "worker_exception;${e.javaClass.simpleName};${e.localizedMessage.orEmpty()}"
            )
            Result.success()
        }
    }

    private fun createForegroundInfo(): ForegroundInfo {
        val notification = buildNotification()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(applicationContext, HQSApplication.TRACKING_CHANNEL_ID)
            .setContentTitle("HQS Bluetooth 스캔 중")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val KEY_SCHEDULED_AT_MS = "scheduled_at_ms"
        private const val TAG = "BleScanWorker"
        private const val NOTIFICATION_ID = 1002
        private const val MAX_ALLOWED_LATENESS_MS = 10 * 60 * 1000L
    }
}
