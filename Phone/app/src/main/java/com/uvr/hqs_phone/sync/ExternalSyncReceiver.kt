package com.uvr.hqs_phone.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class ExternalSyncReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SYNC_NOW) return
        val requestedDate = intent.getStringExtra(EXTRA_REQUESTED_DATE)
        val participantId = intent.getStringExtra(EXTRA_PARTICIPANT_ID)
        PhoneSyncScheduler.enqueueExternalSync(context, requestedDate, participantId)
        Log.d(TAG, "External phone sync requested: $requestedDate participantId=$participantId")
    }

    companion object {
        const val ACTION_SYNC_NOW = "com.uvr.hqs_phone.action.SYNC_NOW"
        const val EXTRA_REQUESTED_DATE = "com.uvr.hqs_phone.extra.REQUESTED_DATE"
        const val EXTRA_PARTICIPANT_ID = "com.uvr.hqs_phone.extra.PARTICIPANT_ID"
        private const val TAG = "ExternalSyncReceiver"
    }
}
