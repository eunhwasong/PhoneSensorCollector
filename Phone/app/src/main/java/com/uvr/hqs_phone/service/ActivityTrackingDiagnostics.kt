package com.uvr.hqs_phone.service

import android.content.Context
import android.util.Log

object ActivityTrackingDiagnostics {
    private const val TAG = "ActivityTrackingDiag"
    private const val PREFS = "activity_tracking_diagnostics"

    fun record(context: Context, stage: String, message: String, throwable: Throwable? = null) {
        val timestamp = System.currentTimeMillis()
        if (throwable == null) {
            Log.d(TAG, "$stage: $message")
        } else {
            Log.e(TAG, "$stage: $message", throwable)
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong("last_timestamp_ms", timestamp)
            .putString("last_stage", stage)
            .putString("last_message", message)
            .apply()
    }

    fun increment(context: Context, key: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt(key, prefs.getInt(key, 0) + 1)
            .putLong("${key}_last_timestamp_ms", System.currentTimeMillis())
            .apply()
    }
}
