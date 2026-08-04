package com.uvr.hqs_phone.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.uvr.hqs_phone.HQSApplication.Companion.TRACKING_CHANNEL_ID
import com.uvr.hqs_phone.HQSApplication.Companion.TRACKING_NOTIFICATION_ID
import com.uvr.hqs_phone.MainActivity
import com.uvr.hqs_phone.R
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.sync.CollectionResumeScheduler
import com.uvr.hqs_phone.sync.SensorRecoveryScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DataCollectionService : LifecycleService() {

    companion object {
        private const val TAG = "DataCollectionService"
        private const val PERIOD_CHECK_INTERVAL_MS = 60_000L
        var isRunning = false
        @Volatile var skipFlushOnDestroy = false
    }

    private lateinit var physicalTracker: PhysicalTracker
    private lateinit var digitalTracker: DigitalTracker
    private lateinit var socialTracker: SocialCallTracker
    private var digitalJob: Job? = null
    private var periodGuardJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
        ActivityTrackingDiagnostics.record(this, "service_created", "DataCollectionService.onCreate")

        if (!UserPreferences.isExperimentActiveTodayBlocking(this)) {
            Log.d(TAG, "Experiment period inactive; stopping collection service")
            ActivityTrackingDiagnostics.record(this, "service_stopped_outside_experiment_period", "onCreate")
            CollectionResumeScheduler.scheduleNextResume(applicationContext)
            stopSelf()
            return
        }

        isRunning = true
        skipFlushOnDestroy = false
        CollectionResumeScheduler.cancel(applicationContext)

        physicalTracker = PhysicalTracker(this)
        digitalTracker = DigitalTracker(this)
        socialTracker = SocialCallTracker(this)

        startForeground(TRACKING_NOTIFICATION_ID, buildNotification())
        StepEvidenceTracker.register(this)
        ActivityTrackingDiagnostics.record(this, "step_counter_register_requested", "StepEvidenceTracker.register called")
        physicalTracker.register()
        socialTracker.register()
        startDigitalTracking()
        startExperimentPeriodGuard()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        ActivityTrackingDiagnostics.record(this, "service_destroyed", "DataCollectionService.onDestroy")
        if (this::physicalTracker.isInitialized) {
            physicalTracker.unregister()
        }
        StepEvidenceTracker.unregister()
        if (this::socialTracker.isInitialized) {
            socialTracker.unregister()
        }
        digitalJob?.cancel()
        periodGuardJob?.cancel()
        if (!skipFlushOnDestroy && this::digitalTracker.isInitialized) {
            lifecycleScope.launch(Dispatchers.IO) {
                digitalTracker.flushOpenSessions()
            }
        }
        super.onDestroy()
        Log.d(TAG, "Service destroyed")
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        ActivityTrackingDiagnostics.record(this, "task_removed", "Scheduling immediate sensor recovery")
        SensorRecoveryScheduler.enqueueImmediateRecovery(applicationContext)
    }

    private fun startDigitalTracking() {
        digitalJob = lifecycleScope.launch(Dispatchers.IO) {
            digitalTracker.runLoop()
        }
    }

    private fun startExperimentPeriodGuard() {
        periodGuardJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(PERIOD_CHECK_INTERVAL_MS)
                if (!UserPreferences.isExperimentActiveToday(applicationContext)) {
                    Log.d(TAG, "Experiment period ended; stopping collection service")
                    skipFlushOnDestroy = true
                    CollectionResumeScheduler.scheduleNextResume(applicationContext)
                    stopSelf()
                    break
                }
            }
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, TRACKING_CHANNEL_ID)
            .setContentTitle("HQS Background 실행 중")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .setOngoing(false)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun updateNotification(status: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, TRACKING_CHANNEL_ID)
            .setContentTitle("HQS Background 실행 중")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(false)
            .setSilent(true)
            .build()
        nm.notify(TRACKING_NOTIFICATION_ID, notification)
    }
}
