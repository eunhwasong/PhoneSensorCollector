package com.uvr.hqs_phone.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.uvr.hqs_phone.data.UserPreferences
import com.uvr.hqs_phone.service.ActivityTrackingDiagnostics
import com.uvr.hqs_phone.util.KstTimeUtils
import java.time.LocalDate
import java.time.LocalTime

object CollectionResumeScheduler {
    private const val TAG = "CollectionResumeScheduler"
    private const val RESUME_ALARM_REQUEST_CODE = 4401
    private const val RESUME_ALARM_ACTION = "com.uvr.hqs_phone.action.COLLECTION_RESUME_ALARM"

    fun scheduleNextResume(context: Context) {
        val nextDate = UserPreferences.nextCollectableExperimentDateBlocking(context)
        if (nextDate == null) {
            cancel(context)
            ActivityTrackingDiagnostics.record(context, "collection_resume_not_scheduled", "no future collectable date")
            return
        }

        val triggerAtMillis = resumeTriggerMillis(nextDate)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = pendingIntent(context)
        val exactAlarmAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && exactAlarmAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact collection resume alarm denied; falling back to inexact alarm", e)
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }

        Log.d(TAG, "Collection resume scheduled at ${KstTimeUtils.formatEpochToReadable(triggerAtMillis)}")
        ActivityTrackingDiagnostics.record(
            context,
            "collection_resume_scheduled",
            "date=$nextDate;trigger=${KstTimeUtils.formatEpochToCsv(triggerAtMillis)}"
        )
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context))
        Log.d(TAG, "Collection resume alarm cancelled")
    }

    internal fun resumeTriggerMillis(date: String): Long {
        val trigger = LocalDate.parse(date)
            .atTime(LocalTime.of(0, 1))
            .atZone(KstTimeUtils.KST)
            .toInstant()
            .toEpochMilli()
        val minimumFutureTrigger = System.currentTimeMillis() + 60_000L
        return maxOf(trigger, minimumFutureTrigger)
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RESUME_ALARM_REQUEST_CODE,
            Intent(context, CollectionResumeAlarmReceiver::class.java).apply {
                action = RESUME_ALARM_ACTION
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

class CollectionResumeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ActivityTrackingDiagnostics.record(context, "collection_resume_alarm_received", intent.action.orEmpty())
        SensorRecoveryScheduler.schedulePeriodicRecovery(context)
        SensorRecoveryScheduler.enqueueImmediateRecovery(context)
    }
}
