package com.uvr.hqs_phone.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.uvr.hqs_phone.util.KstTimeUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hqs_prefs")

object UserPreferences {

    private val PARTICIPANT_ID_KEY = stringPreferencesKey("participant_id")
    private val EXPERIMENT_START_DATE_KEY = stringPreferencesKey("experiment_start_date")
    private val EXPERIMENT_END_DATE_KEY = stringPreferencesKey("experiment_end_date")
    private val ONBOARDING_DONE_KEY = booleanPreferencesKey("onboarding_done")
    private val DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE

    // ── Participant ID ────────────────────────────────────────────────────

    /**
     * Returns the raw participant ID string stored by the researcher/participant
     * (e.g. "01", "3", "12"). Returns "" if not yet set.
     */
    suspend fun getParticipantId(context: Context): String =
        context.dataStore.data.first()[PARTICIPANT_ID_KEY] ?: ""

    /** Persists the raw numeric participant ID string. */
    suspend fun setParticipantId(context: Context, id: String) {
        context.dataStore.edit { it[PARTICIPANT_ID_KEY] = id.trim() }
    }

    /** Live Flow of the raw participant ID — used by the Settings ViewModel. */
    fun participantIdFlow(context: Context): Flow<String> =
        context.dataStore.data.map { it[PARTICIPANT_ID_KEY] ?: "" }

    // ── Experiment Period ─────────────────────────────────────────────────

    suspend fun setExperimentPeriod(context: Context, startDate: String, endDate: String) {
        context.dataStore.edit {
            it[EXPERIMENT_START_DATE_KEY] = startDate.trim()
            it[EXPERIMENT_END_DATE_KEY] = endDate.trim()
        }
    }

    suspend fun getExperimentStartDate(context: Context): String =
        context.dataStore.data.first()[EXPERIMENT_START_DATE_KEY] ?: ""

    suspend fun getExperimentEndDate(context: Context): String =
        context.dataStore.data.first()[EXPERIMENT_END_DATE_KEY] ?: ""

    fun experimentStartDateFlow(context: Context): Flow<String> =
        context.dataStore.data.map { it[EXPERIMENT_START_DATE_KEY] ?: "" }

    fun experimentEndDateFlow(context: Context): Flow<String> =
        context.dataStore.data.map { it[EXPERIMENT_END_DATE_KEY] ?: "" }

    suspend fun isExperimentActiveToday(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return isDateCollectableInExperimentPeriod(
            date = KstTimeUtils.todayKstString(),
            startDate = prefs[EXPERIMENT_START_DATE_KEY],
            endDate = prefs[EXPERIMENT_END_DATE_KEY]
        )
    }

    fun isExperimentActiveTodayBlocking(context: Context): Boolean =
        runBlocking { isExperimentActiveToday(context) }

    suspend fun nextCollectableExperimentDate(context: Context): String? {
        val prefs = context.dataStore.data.first()
        return nextCollectableDateInExperimentPeriod(
            fromDate = KstTimeUtils.todayKstString(),
            startDate = prefs[EXPERIMENT_START_DATE_KEY],
            endDate = prefs[EXPERIMENT_END_DATE_KEY]
        )
    }

    fun nextCollectableExperimentDateBlocking(context: Context): String? =
        runBlocking { nextCollectableExperimentDate(context) }

    suspend fun previousCollectableExperimentDate(context: Context): String? {
        val prefs = context.dataStore.data.first()
        return previousCollectableDateInExperimentPeriod(
            beforeDate = KstTimeUtils.todayKstString(),
            startDate = prefs[EXPERIMENT_START_DATE_KEY],
            endDate = prefs[EXPERIMENT_END_DATE_KEY]
        )
    }

    fun isValidExperimentPeriod(startDate: String, endDate: String): Boolean {
        val start = parseDateOrNull(startDate) ?: return false
        val end = parseDateOrNull(endDate) ?: return false
        return !end.isBefore(start)
    }

    internal fun isDateCollectableInExperimentPeriod(
        date: String,
        startDate: String?,
        endDate: String?
    ): Boolean {
        val current = parseDateOrNull(date) ?: return false
        if (current.dayOfWeek == DayOfWeek.SATURDAY || current.dayOfWeek == DayOfWeek.SUNDAY) {
            return false
        }
        if (startDate.isNullOrBlank() || endDate.isNullOrBlank()) return true
        val start = parseDateOrNull(startDate) ?: return false
        val end = parseDateOrNull(endDate) ?: return false
        return !current.isBefore(start) && !current.isAfter(end)
    }

    internal fun nextCollectableDateInExperimentPeriod(
        fromDate: String,
        startDate: String?,
        endDate: String?
    ): String? {
        val from = parseDateOrNull(fromDate) ?: return null
        val start = startDate?.takeIf { it.isNotBlank() }?.let(::parseDateOrNull)
        val end = endDate?.takeIf { it.isNotBlank() }?.let(::parseDateOrNull)

        if ((startDate?.isNotBlank() == true && start == null) ||
            (endDate?.isNotBlank() == true && end == null)
        ) {
            return null
        }

        var candidate = if (start != null && from.isBefore(start)) start else from
        while (end == null || !candidate.isAfter(end)) {
            if (candidate.dayOfWeek != DayOfWeek.SATURDAY &&
                candidate.dayOfWeek != DayOfWeek.SUNDAY
            ) {
                return candidate.format(DATE_FORMATTER)
            }
            candidate = candidate.plusDays(1)
        }
        return null
    }

    internal fun previousCollectableDateInExperimentPeriod(
        beforeDate: String,
        startDate: String?,
        endDate: String?
    ): String? {
        val before = parseDateOrNull(beforeDate) ?: return null
        val start = startDate?.takeIf { it.isNotBlank() }?.let(::parseDateOrNull)
        val end = endDate?.takeIf { it.isNotBlank() }?.let(::parseDateOrNull)

        if ((startDate?.isNotBlank() == true && start == null) ||
            (endDate?.isNotBlank() == true && end == null)
        ) {
            return null
        }

        var candidate = before.minusDays(1)
        if (end != null && candidate.isAfter(end)) {
            candidate = end
        }
        while (start == null || !candidate.isBefore(start)) {
            if (candidate.dayOfWeek != DayOfWeek.SATURDAY &&
                candidate.dayOfWeek != DayOfWeek.SUNDAY
            ) {
                return candidate.format(DATE_FORMATTER)
            }
            candidate = candidate.minusDays(1)
        }
        return null
    }

    private fun parseDateOrNull(value: String): LocalDate? =
        try {
            LocalDate.parse(value.trim(), DATE_FORMATTER)
        } catch (_: DateTimeParseException) {
            null
        }

    /**
     * Converts a raw participant ID string into the "P"-prefixed, zero-padded format.
     *
     * Examples:
     *   "1"  → "P01"
     *   "01" → "P01"
     *   "12" → "P12"
     *   "100"→ "P100"
     *   ""   → "P00"  (safe fallback for un-set IDs / existing installs)
     */
    fun formattedParticipantId(rawId: String): String {
        val n = rawId.trim().toIntOrNull() ?: return "P00"
        return "P%02d".format(n)
    }

    // ── Onboarding ────────────────────────────────────────────────────────

    suspend fun isOnboardingDone(context: Context): Boolean =
        context.dataStore.data.first()[ONBOARDING_DONE_KEY] ?: false

    suspend fun setOnboardingDone(context: Context) {
        context.dataStore.edit { it[ONBOARDING_DONE_KEY] = true }
    }

    suspend fun resetForFreshTest(context: Context) {
        context.dataStore.edit {
            it.remove(PARTICIPANT_ID_KEY)
            it.remove(EXPERIMENT_START_DATE_KEY)
            it.remove(EXPERIMENT_END_DATE_KEY)
            it.remove(ONBOARDING_DONE_KEY)
        }
    }

    fun onboardingDoneFlow(context: Context): Flow<Boolean> =
        context.dataStore.data.map { it[ONBOARDING_DONE_KEY] ?: false }
}
