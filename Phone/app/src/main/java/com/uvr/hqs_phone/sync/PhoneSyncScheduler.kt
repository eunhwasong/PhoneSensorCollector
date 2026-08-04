package com.uvr.hqs_phone.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.runBlocking

object PhoneSyncScheduler {
    private const val TAG = "PhoneSyncScheduler"
    private const val DAILY_SYNC_ALARM_REQUEST_CODE = 4101
    private const val DAILY_SYNC_ALARM_ACTION = "com.uvr.hqs_phone.action.DAILY_SYNC_ALARM"
    private const val LEGACY_PERIODIC_WORK_NAME = "daily_sync"
    private const val DAILY_ALARM_WORK_NAME = "daily_sync_alarm"
    private const val EXTERNAL_SYNC_WORK_NAME = "external_phone_sync_now"

    fun scheduleNextDailySync(context: Context) {
        cancelLegacyPeriodicWork(context)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            DAILY_SYNC_ALARM_REQUEST_CODE,
            Intent(context, DailySyncAlarmReceiver::class.java).apply {
                action = DAILY_SYNC_ALARM_ACTION
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val triggerAtMillis = System.currentTimeMillis() + KstTimeUtils.millisUntilNextSyncTime()

        val exactAlarmAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && exactAlarmAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm scheduling denied; falling back to inexact alarm", e)
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
        Log.d(TAG, "Next daily phone sync alarm scheduled at ${KstTimeUtils.formatEpochToReadable(triggerAtMillis)}, exact=$exactAlarmAllowed")
    }

    fun enqueueDailySync(context: Context) {
        val requestedDate = runCatching {
            runBlocking { UserPreferences.previousCollectableExperimentDate(context.applicationContext) }
        }.getOrNull()
        enqueueSync(context, DAILY_ALARM_WORK_NAME, requestedDate)
    }

    fun enqueueExternalSync(context: Context, requestedDate: String?, participantId: String?) {
        enqueueSync(context, EXTERNAL_SYNC_WORK_NAME, requestedDate, participantId)
    }

    private fun enqueueSync(
        context: Context,
        workName: String,
        requestedDate: String?,
        participantId: String? = null,
    ) {
        val inputData = Data.Builder().apply {
            if (!requestedDate.isNullOrBlank()) {
                putString(DailySyncWorker.KEY_REQUESTED_DATE, requestedDate)
            }
            if (!participantId.isNullOrBlank()) {
                putString(DailySyncWorker.KEY_PARTICIPANT_ID, participantId)
            }
        }.build()
        val request = OneTimeWorkRequestBuilder<DailySyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(inputData)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        Log.d(TAG, "Phone sync work enqueued: $workName requestedDate=$requestedDate participantId=$participantId")
    }

    private fun cancelLegacyPeriodicWork(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(LEGACY_PERIODIC_WORK_NAME)
    }
}
