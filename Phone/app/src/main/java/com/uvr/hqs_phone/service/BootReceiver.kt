package com.uvr.hqs_phone.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.sync.BleScanScheduler
import com.uvr.hqs_phone.sync.CollectionResumeScheduler
import com.uvr.hqs_phone.sync.DigitalUsageScheduler
import com.uvr.hqs_phone.sync.PhoneSyncScheduler
import com.uvr.hqs_phone.sync.PlaceSampleScheduler
import com.uvr.hqs_phone.sync.SensorRecoveryScheduler
import kotlinx.coroutines.runBlocking

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val onboardingDone = runCatching {
                runBlocking { UserPreferences.isOnboardingDone(context.applicationContext) }
            }.getOrDefault(false)
            if (!onboardingDone) {
                ActivityTrackingDiagnostics.record(context, "boot_receiver_skipped", "onboarding not complete action=$action")
                return
            }

            ActivityTrackingDiagnostics.record(context, "boot_receiver", "received action=$action")
            PhoneSyncScheduler.scheduleNextDailySync(context)
            BleScanScheduler.scheduleNextBleScan(context)
            PlaceSampleScheduler.scheduleNextPlaceSample(context)
            DigitalUsageScheduler.schedulePeriodicBackfill(context)
            DigitalUsageScheduler.enqueueImmediateBackfill(context)
            SensorRecoveryScheduler.schedulePeriodicRecovery(context)
            SensorRecoveryScheduler.enqueueImmediateRecovery(context)
            if (!UserPreferences.isExperimentActiveTodayBlocking(context.applicationContext)) {
                CollectionResumeScheduler.scheduleNextResume(context)
            }
            try {
                val serviceIntent = Intent(context, DataCollectionService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
                ActivityTrackingDiagnostics.record(context, "boot_service_start_requested", "DataCollectionService start requested")
            } catch (e: Exception) {
                Log.e("BootReceiver", "Failed to start DataCollectionService from boot", e)
                ActivityTrackingDiagnostics.record(
                    context,
                    "boot_service_start_failed",
                    e.localizedMessage ?: e.javaClass.simpleName,
                    e
                )
            }
        }
    }
}
