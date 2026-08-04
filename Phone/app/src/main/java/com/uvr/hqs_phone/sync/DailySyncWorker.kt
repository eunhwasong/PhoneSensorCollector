package com.uvr.hqs_phone.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

class DailySyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "Daily sync worker started")
        val requestedDate = inputData.getString(KEY_REQUESTED_DATE)
        val participantId = inputData.getString(KEY_PARTICIPANT_ID)
        return try {
            val result = withTimeout(SYNC_TIMEOUT_MS) {
                SyncManager.sync(applicationContext, requestedDate, participantId)
            }
            when (result) {
                is SyncManager.SyncResult.Success -> {
                    Log.d(TAG, "Daily sync complete: ${result.uploadedCount} records uploaded")
                    Result.success()
                }
                is SyncManager.SyncResult.Failure -> {
                    Log.w(TAG, "Daily sync failed (${result.message}), scheduling retry")
                    Result.retry()
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Daily sync timed out, scheduling retry")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "DailySyncWorker"
        private const val SYNC_TIMEOUT_MS = 60_000L
        const val KEY_REQUESTED_DATE = "requested_date"
        const val KEY_PARTICIPANT_ID = "participant_id"
    }
}
