package com.uvr.hqs_phone.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransitionResult
import com.uvr.hqs_phone.data.UserPreferences

class ActivityTransitionReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ActivityTransitionRcvr"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!UserPreferences.isExperimentActiveTodayBlocking(context)) {
            Log.d(TAG, "Ignoring activity callback outside experiment period")
            return
        }

        if (ActivityRecognitionResult.hasResult(intent)) {
            val result = ActivityRecognitionResult.extractResult(intent) ?: return
            val mostLikely = result.probableActivities
                .filter { it.type in PhysicalTracker.TRACKED_ACTIVITIES }
                .maxByOrNull { it.confidence }
                ?: return
            val eventTimeMs = System.currentTimeMillis()
            Log.d(TAG, "Sample: type=${mostLikely.type} confidence=${mostLikely.confidence}")
            ActivityTrackingDiagnostics.increment(context, "sample_callbacks")
            ActivityTrackingDiagnostics.record(
                context,
                "sample_callback",
                "type=${mostLikely.type}, confidence=${mostLikely.confidence}"
            )
            PhysicalTracker.handleActivitySample(
                context = context,
                activityType = mostLikely.type,
                confidence = mostLikely.confidence,
                eventTimeMs = eventTimeMs
            )
            return
        }

        if (!ActivityTransitionResult.hasResult(intent)) return
        val result = ActivityTransitionResult.extractResult(intent) ?: return

        for (event in result.transitionEvents) {
            val type = event.activityType
            val transition = event.transitionType
            val timeMs = event.elapsedRealTimeNanos / 1_000_000 +
                    (System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime())

            Log.d(TAG, "Transition: type=$type transition=$transition")
            ActivityTrackingDiagnostics.increment(context, "transition_callbacks")
            ActivityTrackingDiagnostics.record(
                context,
                "transition_callback",
                "type=$type, transition=$transition"
            )

            when (transition) {
                ActivityTransition.ACTIVITY_TRANSITION_ENTER ->
                    PhysicalTracker.handleEnterEvent(context, type, timeMs)
                ActivityTransition.ACTIVITY_TRANSITION_EXIT ->
                    PhysicalTracker.handleExitEvent(context, type, timeMs)
            }
        }
    }
}
