package com.uvr.hqs_phone.service

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.util.Log
import com.uvr.hqs_phone.data.db.LifelogDatabase
import com.uvr.hqs_phone.data.db.LifelogEntity
import com.uvr.hqs_phone.privacy.ContactAnonymizer
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Observes [CallLog.Calls.CONTENT_URI] and inserts SOCIAL entries into the
 * lifelog Room database whenever a qualifying call (non-zero duration, not missed
 * or rejected) is logged by the OS.
 *
 * Registration / unregistration is managed by [DataCollectionService].
 *
 * Requires runtime permission: READ_CALL_LOG.
 * If any permission is absent the observer silently no-ops.
 */
class SocialCallTracker(private val context: Context) {

    companion object {
        private const val TAG = "SocialCallTracker"
        private const val PREFS = "social_call_tracking_state"
        private const val LAST_CALL_BACKFILL_MS = "last_call_backfill_ms"
        private const val BACKFILL_WINDOW_MS = 24 * 60 * 60 * 1000L
        /** Number of most-recent rows to query when the observer fires. */
        private const val QUERY_LIMIT = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            super.onChange(selfChange)
            scope.launch { handleCallLogChange() }
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────

    fun register() {
        try {
            context.contentResolver.registerContentObserver(
                CallLog.Calls.CONTENT_URI,
                /* notifyForDescendants = */ true,
                observer
            )
            Log.d(TAG, "ContentObserver registered on CallLog")
            scope.launch { backfillRecentCalls() }
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing READ_CALL_LOG permission — social tracking disabled")
        }
    }

    fun unregister() {
        context.contentResolver.unregisterContentObserver(observer)
        Log.d(TAG, "ContentObserver unregistered")
    }

    // ── Core logic ────────────────────────────────────────────────────────

    private suspend fun handleCallLogChange() {
        try {
            val (startTimeMs, durationMs, contactIdentifier, callType) = queryLatestCall() ?: return
            insertCallIfQualifies(startTimeMs, durationMs, contactIdentifier, callType)
        } catch (e: SecurityException) {
            Log.w(TAG, "READ_CALL_LOG denied at query time — skipping")
        } catch (e: Exception) {
            Log.e(TAG, "Error processing call log: ${e.message}", e)
        }
    }

    suspend fun backfillRecentCalls() {
        try {
            val now = System.currentTimeMillis()
            val fromMs = initialBackfillStart(now)
            queryCallsSince(fromMs).forEach { call ->
                insertCallIfQualifies(
                    startTimeMs = call.startTimeMs,
                    durationMs = call.durationMs,
                    contactIdentifier = call.contactIdentifier,
                    callType = call.callType
                )
            }
            rememberBackfillTime(now)
        } catch (e: SecurityException) {
            Log.w(TAG, "READ_CALL_LOG denied during backfill")
        } catch (e: Exception) {
            Log.e(TAG, "Error backfilling call log: ${e.message}", e)
        }
    }

    private suspend fun insertCallIfQualifies(
        startTimeMs: Long,
        durationMs: Long,
        contactIdentifier: String,
        callType: Int
    ) {
        if (durationMs <= 0L) {
            Log.d(TAG, "Skipping zero-duration call (missed/rejected)")
            return
        }
        if (callType == CallLog.Calls.MISSED_TYPE || callType == CallLog.Calls.REJECTED_TYPE) {
            Log.d(TAG, "Skipping missed/rejected call")
            return
        }

        val endTimeMs = startTimeMs + durationMs
        val contactId = ContactAnonymizer.anonymizedId(context, contactIdentifier)
        val direction = when (callType) {
            CallLog.Calls.INCOMING_TYPE -> "incoming"
            CallLog.Calls.OUTGOING_TYPE -> "outgoing"
            else -> "unknown"
        }

        val segments = KstTimeUtils.splitAtMidnight(startTimeMs, endTimeMs)
        val dao = LifelogDatabase.getDatabase(context).lifelogDao()

        segments.forEach { (date, start, end) ->
            val insertedId = dao.insertSocialIfAbsent(
                LifelogEntity(
                    date = date,
                    category = "SOCIAL",
                    name = contactId,
                    startTime = start,
                    endTime = end,
                    duration = end - start,
                    socialDirection = direction
                )
            )
            if (insertedId >= 0L) {
                Log.d(TAG, "Inserted SOCIAL: $contactId  $direction  $date  ${(end - start) / 1000}s")
            }
        }
    }

    /**
     * Queries the single most-recent call log entry.
     * Returns null if no entry found or permission is denied.
     */
    private fun queryLatestCall(): CallEntry? {
        return queryCalls(limit = QUERY_LIMIT, sinceMs = null).firstOrNull()
    }

    private fun queryCallsSince(sinceMs: Long): List<CallEntry> =
        queryCalls(limit = null, sinceMs = sinceMs)

    private fun queryCalls(limit: Int?, sinceMs: Long?): List<CallEntry> {
        val projection = arrayOf(
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE
        )
        return try {
            val selection = sinceMs?.let { "${CallLog.Calls.DATE} >= ?" }
            val selectionArgs = sinceMs?.let { arrayOf(it.toString()) }
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val calls = mutableListOf<CallEntry>()
                while (cursor.moveToNext() && (limit == null || calls.size < limit)) {
                    val dateMs = cursor.getLong(cursor.getColumnIndexOrThrow(CallLog.Calls.DATE))
                    val durationSec = cursor.getLong(cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION))
                    val cachedName = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME))
                    val number = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER))
                    val type = cursor.getInt(cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE))

                    val identifier = when {
                        !number.isNullOrBlank() -> number.trim()
                        !cachedName.isNullOrBlank() -> cachedName.trim()
                        else -> "Unknown"
                    }

                    calls.add(
                        CallEntry(
                            startTimeMs = dateMs,
                            durationMs = durationSec * 1_000L,
                            contactIdentifier = identifier,
                            callType = type
                        )
                    )
                }
                calls
            } ?: emptyList()
        } catch (e: SecurityException) {
            Log.w(TAG, "Permission denied when querying call log")
            emptyList()
        }
    }

    private fun initialBackfillStart(now: Long): Long {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(LAST_CALL_BACKFILL_MS, 0L)
        return when {
            stored in 1 until now -> stored - 60_000L
            else -> now - BACKFILL_WINDOW_MS
        }
    }

    private fun rememberBackfillTime(timestamp: Long) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(LAST_CALL_BACKFILL_MS, timestamp)
            .apply()
    }

    private data class CallEntry(
        val startTimeMs: Long,
        val durationMs: Long,
        val contactIdentifier: String,
        val callType: Int
    )
}
