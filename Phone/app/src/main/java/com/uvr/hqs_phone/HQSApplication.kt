package com.uvr.hqs_phone

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.sync.BleScanScheduler
import com.uvr.hqs_phone.sync.CollectionResumeScheduler
import com.uvr.hqs_phone.sync.DigitalUsageScheduler
import com.uvr.hqs_phone.sync.PhoneSyncScheduler
import com.uvr.hqs_phone.sync.PlaceSampleScheduler
import com.uvr.hqs_phone.sync.SensorRecoveryScheduler
import kotlinx.coroutines.runBlocking

class HQSApplication : Application() {

    companion object {
        private const val TAG = "HQSApplication"
        const val TRACKING_CHANNEL_ID = "hqs_tracking_channel"
        const val TRACKING_NOTIFICATION_ID = 1001
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val onboardingDone = runCatching {
            runBlocking { UserPreferences.isOnboardingDone(applicationContext) }
        }.getOrDefault(false)
        if (!onboardingDone) {
            Log.d(TAG, "Skipping background schedulers until onboarding is complete")
            return
        }

        runCatching {
            PhoneSyncScheduler.scheduleNextDailySync(this)
            BleScanScheduler.scheduleNextBleScan(this)
            PlaceSampleScheduler.scheduleNextPlaceSample(this)
            DigitalUsageScheduler.schedulePeriodicBackfill(this)
            SensorRecoveryScheduler.schedulePeriodicRecovery(this)
            if (!UserPreferences.isExperimentActiveTodayBlocking(this)) {
                CollectionResumeScheduler.scheduleNextResume(this)
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to schedule background work on app startup", e)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            TRACKING_CHANNEL_ID,
            "HQS Tracking Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent notification for the HQS data collection service"
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

}
