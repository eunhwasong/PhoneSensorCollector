package com.uvr.hqs_phone.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import com.uvr.hqs_phone.data.db.LifelogDatabase
import com.uvr.hqs_phone.data.db.LifelogEntity
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PhysicalTracker(private val context: Context) {

    companion object {
        private const val TAG = "PhysicalTracker"
        private const val STILL_CLOSE_DELAY_MS = 2 * 60 * 1000L
        private const val MERGE_GAP_MS = 3 * 60 * 1000L
        private const val MIN_PHYSICAL_SESSION_MS = 60 * 1000L
        private const val MIN_VEHICLE_SESSION_MS = 3 * 60 * 1000L
        private const val VEHICLE_CONFIRM_DELAY_MS = 3 * 60 * 1000L
        private const val VEHICLE_WALKING_EVIDENCE_MIN_STEPS = 20f
        private const val ACTIVITY_SAMPLE_INTERVAL_MS = 60 * 1000L
        private const val MIN_SAMPLE_CONFIDENCE = 60
        private const val TRANSITION_REQUEST_CODE = 100
        private const val SAMPLE_REQUEST_CODE = 101
        private const val ACTION_TRANSITION = "com.uvr.hqs_phone.action.ACTIVITY_TRANSITION"
        private const val ACTION_SAMPLE = "com.uvr.hqs_phone.action.ACTIVITY_SAMPLE"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var pendingStillCloseJob: Job? = null
        private var pendingVehicleConfirmJob: Job? = null
        private var pendingVehicleStartMs: Long? = null

        val TRACKED_ACTIVITIES = listOf(
            DetectedActivity.WALKING,
            DetectedActivity.RUNNING,
            DetectedActivity.ON_BICYCLE,
            DetectedActivity.IN_VEHICLE,
            DetectedActivity.STILL
        )

        fun activityName(type: Int) = when (type) {
            DetectedActivity.WALKING -> "WALKING"
            DetectedActivity.RUNNING -> "RUNNING"
            DetectedActivity.ON_BICYCLE -> "ON_BICYCLE"
            DetectedActivity.IN_VEHICLE -> "IN_VEHICLE"
            DetectedActivity.STILL -> "STILL"
            else -> "UNKNOWN"
        }

        /** Called from ActivityTransitionReceiver — handles DB writes outside service scope. */
        fun handleEnterEvent(context: Context, activityType: Int, eventTimeMs: Long) {
            ActivityTrackingDiagnostics.record(
                context,
                "transition_enter",
                "activity=${activityName(activityType)}, eventTimeMs=$eventTimeMs"
            )
            if (activityType == DetectedActivity.STILL) {
                scheduleStillClose(context, eventTimeMs)
                return
            }
            cancelPendingStillClose()
            if (activityType == DetectedActivity.IN_VEHICLE) {
                scheduleVehicleConfirmation(context, eventTimeMs)
                return
            }
            cancelPendingVehicleConfirmation()
            val name = activityName(activityType)
            scope.launch {
                val dao = LifelogDatabase.getDatabase(context).lifelogDao()
                closeOtherOpenSessions(context, dao, name, eventTimeMs)
                ensureOpenSession(context, dao, name, eventTimeMs)
            }
        }

        fun handleExitEvent(context: Context, activityType: Int, eventTimeMs: Long) {
            ActivityTrackingDiagnostics.record(
                context,
                "transition_exit",
                "activity=${activityName(activityType)}, eventTimeMs=$eventTimeMs"
            )
            if (activityType == DetectedActivity.STILL) return // not tracked
            val name = activityName(activityType)
            scope.launch {
                val dao = LifelogDatabase.getDatabase(context).lifelogDao()
                if (activityType == DetectedActivity.IN_VEHICLE) {
                    val pendingStart = pendingVehicleStartMs
                    if (pendingStart != null) {
                        pendingVehicleConfirmJob?.cancel()
                        pendingVehicleConfirmJob = null
                        pendingVehicleStartMs = null
                        if (hasWalkingEvidence(pendingStart, eventTimeMs)) {
                            saveClosedSession(dao, "WALKING", pendingStart, eventTimeMs)
                            Log.d(TAG, "Converted pending IN_VEHICLE to WALKING on exit")
                        } else {
                            Log.d(TAG, "Discarded unconfirmed IN_VEHICLE before confirm delay")
                        }
                        return@launch
                    }
                }
                closeSession(context, dao, name, eventTimeMs)
            }
        }

        fun handleActivitySample(
            context: Context,
            activityType: Int,
            confidence: Int,
            eventTimeMs: Long
        ) {
            ActivityTrackingDiagnostics.record(
                context,
                "sample_received",
                "activity=${activityName(activityType)}, confidence=$confidence, eventTimeMs=$eventTimeMs"
            )
            if (confidence < MIN_SAMPLE_CONFIDENCE) {
                Log.d(TAG, "Ignored low-confidence sample: ${activityName(activityType)} $confidence")
                ActivityTrackingDiagnostics.record(
                    context,
                    "sample_ignored_low_confidence",
                    "activity=${activityName(activityType)}, confidence=$confidence"
                )
                return
            }
            if (activityType == DetectedActivity.STILL) {
                finalizePendingVehicle(context, eventTimeMs)
                closeAllOpenSessions(context, eventTimeMs)
                return
            }
            if (activityType !in TRACKED_ACTIVITIES) return

            cancelPendingStillClose()
            cancelPendingVehicleConfirmation()
            val name = activityName(activityType)
            scope.launch {
                val dao = LifelogDatabase.getDatabase(context).lifelogDao()
                closeOtherOpenSessions(context, dao, name, eventTimeMs)
                ensureOpenSession(context, dao, name, eventTimeMs)
            }
        }

        private fun scheduleStillClose(context: Context, eventTimeMs: Long) {
            pendingStillCloseJob?.cancel()
            pendingStillCloseJob = scope.launch {
                delay(STILL_CLOSE_DELAY_MS)
                finalizePendingVehicle(context, eventTimeMs + STILL_CLOSE_DELAY_MS)
                closeAllOpenSessions(context, eventTimeMs + STILL_CLOSE_DELAY_MS)
            }
            Log.d(TAG, "Scheduled STILL close after ${STILL_CLOSE_DELAY_MS / 1000}s")
        }

        private fun cancelPendingStillClose() {
            pendingStillCloseJob?.cancel()
            pendingStillCloseJob = null
        }

        private fun scheduleVehicleConfirmation(context: Context, eventTimeMs: Long) {
            pendingVehicleConfirmJob?.cancel()
            pendingVehicleStartMs = eventTimeMs
            pendingVehicleConfirmJob = scope.launch {
                delay(VEHICLE_CONFIRM_DELAY_MS)
                val startMs = pendingVehicleStartMs ?: return@launch
                val confirmTimeMs = startMs + VEHICLE_CONFIRM_DELAY_MS
                val dao = LifelogDatabase.getDatabase(context).lifelogDao()
                val correctedName = if (hasWalkingEvidence(startMs, confirmTimeMs)) {
                    "WALKING"
                } else {
                    "IN_VEHICLE"
                }
                pendingVehicleStartMs = null
                pendingVehicleConfirmJob = null
                openSession(context, dao, correctedName, startMs)
                Log.d(TAG, "Confirmed pending IN_VEHICLE as $correctedName")
            }
            Log.d(TAG, "Scheduled IN_VEHICLE confirmation after ${VEHICLE_CONFIRM_DELAY_MS / 1000}s")
        }

        private fun cancelPendingVehicleConfirmation() {
            pendingVehicleConfirmJob?.cancel()
            pendingVehicleConfirmJob = null
            pendingVehicleStartMs = null
        }

        private fun hasWalkingEvidence(startMs: Long, endMs: Long): Boolean =
            StepEvidenceTracker.hasWalkingEvidence(
                startMs = startMs,
                endMs = endMs,
                minSteps = VEHICLE_WALKING_EVIDENCE_MIN_STEPS,
            )

        private fun finalizePendingVehicle(context: Context, endTimeMs: Long) {
            val pendingStart = pendingVehicleStartMs ?: return
            pendingVehicleConfirmJob?.cancel()
            pendingVehicleConfirmJob = null
            pendingVehicleStartMs = null
            scope.launch {
                val dao = LifelogDatabase.getDatabase(context).lifelogDao()
                val correctedName = if (hasWalkingEvidence(pendingStart, endTimeMs)) {
                    "WALKING"
                } else {
                    "IN_VEHICLE"
                }
                saveClosedSession(dao, correctedName, pendingStart, endTimeMs)
                Log.d(TAG, "Finalized pending IN_VEHICLE as $correctedName")
            }
        }

        private fun closeAllOpenSessions(context: Context, endTimeMs: Long) {
            scope.launch {
                val dao = LifelogDatabase.getDatabase(context).lifelogDao()
                listOf("WALKING", "RUNNING", "ON_BICYCLE", "IN_VEHICLE").forEach { name ->
                    closeSession(context, dao, name, endTimeMs)
                }
            }
        }

        private suspend fun closeOtherOpenSessions(
            context: Context,
            dao: com.uvr.hqs_phone.data.db.LifelogDao,
            activeName: String,
            endTimeMs: Long
        ) {
            listOf("WALKING", "RUNNING", "ON_BICYCLE", "IN_VEHICLE")
                .filter { it != activeName }
                .forEach { name -> closeSession(context, dao, name, endTimeMs) }
        }

        private suspend fun closeSession(
            context: Context,
            dao: com.uvr.hqs_phone.data.db.LifelogDao,
            name: String,
            endTimeMs: Long
        ) {
            val open = dao.getOpenPhysicalSession(name) ?: return
            val minDurationMs = minDurationFor(name)
            val segments = KstTimeUtils.splitAtMidnight(open.startTime, endTimeMs)
            segments.forEachIndexed { index, (date, start, end) ->
                val duration = end - start
                if (index == 0) {
                    if (duration < minDurationMs) {
                        dao.deleteById(open.id)
                        Log.d(TAG, "Discarded short session: $name, duration=${duration}ms")
                        ActivityTrackingDiagnostics.record(
                            context,
                            "physical_session_discarded",
                            "activity=$name, durationMs=$duration, reason=too_short"
                        )
                    } else {
                        dao.update(open.copy(date = date, endTime = end, duration = duration))
                        ActivityTrackingDiagnostics.record(
                            context,
                            "physical_session_closed",
                            "activity=$name, date=$date, durationMs=$duration"
                        )
                    }
                } else {
                    if (duration >= minDurationMs) {
                        dao.insert(
                            LifelogEntity(
                                date = date,
                                category = "PHYSICAL",
                                name = name,
                                startTime = start,
                                endTime = end,
                                duration = duration
                            )
                        )
                        ActivityTrackingDiagnostics.record(
                            context,
                            "physical_session_split_inserted",
                            "activity=$name, date=$date, durationMs=$duration"
                        )
                    }
                }
            }
            Log.d(TAG, "Closed session: $name, segments=${segments.size}")
        }

        private suspend fun openSession(
            context: Context,
            dao: com.uvr.hqs_phone.data.db.LifelogDao,
            name: String,
            eventTimeMs: Long,
        ) {
            closeSession(context, dao, name, eventTimeMs)
            val merged = reopenRecentSessionIfCloseEnough(dao, name, eventTimeMs)
            if (merged) {
                Log.d(TAG, "Merged short gap back into session: $name at $eventTimeMs")
                return
            }
            val dateStr = KstTimeUtils.epochToKstDate(eventTimeMs)
            dao.insert(
                LifelogEntity(
                    date = dateStr,
                    category = "PHYSICAL",
                    name = name,
                    startTime = eventTimeMs,
                    endTime = 0L,
                    duration = 0L
                )
            )
            Log.d(TAG, "Opened session: $name at $eventTimeMs")
            ActivityTrackingDiagnostics.record(
                context,
                "physical_session_opened",
                "activity=$name, date=$dateStr, startTimeMs=$eventTimeMs"
            )
        }

        private suspend fun ensureOpenSession(
            context: Context,
            dao: com.uvr.hqs_phone.data.db.LifelogDao,
            name: String,
            eventTimeMs: Long,
        ) {
            if (dao.getOpenPhysicalSession(name) != null) {
                ActivityTrackingDiagnostics.record(
                    context,
                    "physical_session_already_open",
                    "activity=$name, eventTimeMs=$eventTimeMs"
                )
                return
            }
            openSession(context, dao, name, eventTimeMs)
        }

        private suspend fun saveClosedSession(
            dao: com.uvr.hqs_phone.data.db.LifelogDao,
            name: String,
            startTimeMs: Long,
            endTimeMs: Long,
        ) {
            val minDurationMs = minDurationFor(name)
            KstTimeUtils.splitAtMidnight(startTimeMs, endTimeMs).forEach { (date, start, end) ->
                val duration = end - start
                if (duration >= minDurationMs) {
                    dao.insert(
                        LifelogEntity(
                            date = date,
                            category = "PHYSICAL",
                            name = name,
                            startTime = start,
                            endTime = end,
                            duration = duration
                        )
                    )
                }
            }
        }

        private fun minDurationFor(name: String): Long =
            if (name == "IN_VEHICLE") MIN_VEHICLE_SESSION_MS else MIN_PHYSICAL_SESSION_MS

        private suspend fun reopenRecentSessionIfCloseEnough(
            dao: com.uvr.hqs_phone.data.db.LifelogDao,
            name: String,
            eventTimeMs: Long
        ): Boolean {
            val recent = dao.getRecentClosedPhysicalSession(
                name = name,
                sinceMs = eventTimeMs - MERGE_GAP_MS,
                beforeMs = eventTimeMs
            ) ?: return false
            dao.update(recent.copy(endTime = 0L, duration = 0L))
            return true
        }
    }

    private val client = ActivityRecognition.getClient(context)

    private val transitionPendingIntent: PendingIntent by lazy {
        val intent = Intent(context, ActivityTransitionReceiver::class.java).apply {
            action = ACTION_TRANSITION
        }
        PendingIntent.getBroadcast(
            context, TRANSITION_REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    private val samplePendingIntent: PendingIntent by lazy {
        val intent = Intent(context, ActivityTransitionReceiver::class.java).apply {
            action = ACTION_SAMPLE
        }
        PendingIntent.getBroadcast(
            context, SAMPLE_REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    fun register() {
        val transitions = TRACKED_ACTIVITIES.flatMap { activity ->
            listOf(
                ActivityTransition.Builder()
                    .setActivityType(activity)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                    .build(),
                ActivityTransition.Builder()
                    .setActivityType(activity)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                    .build()
            )
        }
        val request = ActivityTransitionRequest(transitions)
        client.requestActivityTransitionUpdates(request, transitionPendingIntent)
            .addOnSuccessListener {
                Log.d(TAG, "Activity transition updates registered")
                ActivityTrackingDiagnostics.record(
                    context,
                    "transition_registration_success",
                    "registeredActivities=${TRACKED_ACTIVITIES.size}"
                )
            }
            .addOnFailureListener {
                Log.e(TAG, "Failed to register transitions: ${it.message}")
                ActivityTrackingDiagnostics.record(
                    context,
                    "transition_registration_failed",
                    it.message ?: it.javaClass.simpleName,
                    it
                )
            }
        client.requestActivityUpdates(ACTIVITY_SAMPLE_INTERVAL_MS, samplePendingIntent)
            .addOnSuccessListener {
                Log.d(TAG, "Activity sample updates registered every ${ACTIVITY_SAMPLE_INTERVAL_MS / 1000}s")
                ActivityTrackingDiagnostics.record(
                    context,
                    "sample_registration_success",
                    "intervalMs=$ACTIVITY_SAMPLE_INTERVAL_MS"
                )
            }
            .addOnFailureListener {
                Log.e(TAG, "Failed to register activity samples: ${it.message}")
                ActivityTrackingDiagnostics.record(
                    context,
                    "sample_registration_failed",
                    it.message ?: it.javaClass.simpleName,
                    it
                )
            }
    }

    fun unregister() {
        client.removeActivityTransitionUpdates(transitionPendingIntent)
            .addOnSuccessListener {
                Log.d(TAG, "Activity transition updates removed")
                ActivityTrackingDiagnostics.record(context, "transition_registration_removed", "removed")
            }
        client.removeActivityUpdates(samplePendingIntent)
            .addOnSuccessListener {
                Log.d(TAG, "Activity sample updates removed")
                ActivityTrackingDiagnostics.record(context, "sample_registration_removed", "removed")
            }
    }
}
