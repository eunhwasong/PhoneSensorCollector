package com.uvr.hqs_phone.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.uvr.hqs_phone.util.KstTimeUtils

object PlaceSampleScheduler {
    private const val TAG = "PlaceSampleScheduler"
    private const val PLACE_SAMPLE_ALARM_REQUEST_CODE = 4301
    private const val PLACE_SAMPLE_ALARM_ACTION = "com.uvr.hqs_phone.action.PLACE_SAMPLE_ALARM"
    private const val PLACE_SAMPLE_WORK_NAME = "scheduled_place_sample"
    private const val EXTRA_SCHEDULED_AT_MS = "scheduled_at_ms"
    private val SAMPLE_HOURS = listOf(1, 3, 9, 11, 13, 15, 17, 19, 21, 23)

    fun scheduleNextPlaceSample(context: Context) {
        val triggerAtMillis = nextTriggerMillis()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            PLACE_SAMPLE_ALARM_REQUEST_CODE,
            Intent(context, PlaceSampleAlarmReceiver::class.java).apply {
                action = PLACE_SAMPLE_ALARM_ACTION
                putExtra(EXTRA_SCHEDULED_AT_MS, triggerAtMillis)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exactAlarmAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && exactAlarmAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact place sample alarm scheduling denied; falling back to inexact alarm", e)
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
        Log.d(TAG, "Next place sample scheduled at ${KstTimeUtils.formatEpochToReadable(triggerAtMillis)}")
    }

    fun enqueuePlaceSample(context: Context, scheduledAtMillis: Long = System.currentTimeMillis()) {
        val input = Data.Builder()
            .putLong(PlaceSampleWorker.KEY_SCHEDULED_AT_MS, scheduledAtMillis)
            .build()
        val request = OneTimeWorkRequestBuilder<PlaceSampleWorker>()
            .setInputData(input)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            PLACE_SAMPLE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.d(TAG, "Place sample work enqueued for ${KstTimeUtils.formatEpochToReadable(scheduledAtMillis)}")
    }

    private fun nextTriggerMillis(): Long {
        val now = KstTimeUtils.nowKst()
        val todayTrigger = SAMPLE_HOURS
            .map { hour -> now.toLocalDate().atTime(hour, 0).atZone(KstTimeUtils.KST) }
            .firstOrNull { it.isAfter(now) }

        val next = todayTrigger ?: now.toLocalDate()
            .plusDays(1)
            .atTime(SAMPLE_HOURS.first(), 0)
            .atZone(KstTimeUtils.KST)

        return next.toInstant().toEpochMilli()
    }
}

class PlaceSampleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduledAtMillis = intent.getLongExtra("scheduled_at_ms", System.currentTimeMillis())
        PlaceSampleScheduler.enqueuePlaceSample(context, scheduledAtMillis)
        PlaceSampleScheduler.scheduleNextPlaceSample(context)
    }
}
