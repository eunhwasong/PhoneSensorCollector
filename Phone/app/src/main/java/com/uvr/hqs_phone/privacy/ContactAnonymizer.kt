package com.uvr.hqs_phone.privacy

import android.content.Context
import com.uvr.hqs_phone.data.UserPreferences
import java.security.MessageDigest

object ContactAnonymizer {
    private const val PREFS_NAME = "hqs_contact_map"
    private const val NEXT_INDEX_KEY = "next_contact_index"

    suspend fun anonymizedId(context: Context, rawNumberOrName: String): String {
        val participant = UserPreferences.formattedParticipantId(
            UserPreferences.getParticipantId(context)
        )
        val normalized = normalize(rawNumberOrName)
        val digest = sha256("$participant:$normalized")
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(digest, null)?.let { return it }

        val next = prefs.getInt(NEXT_INDEX_KEY, 1)
        val id = "contact_%03d".format(next)
        prefs.edit()
            .putString(digest, id)
            .putInt(NEXT_INDEX_KEY, next + 1)
            .apply()
        return id
    }

    private fun normalize(value: String): String {
        val digits = value.filter { it.isDigit() || it == '+' }
        return digits.ifBlank { value.trim().lowercase() }.ifBlank { "unknown" }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
