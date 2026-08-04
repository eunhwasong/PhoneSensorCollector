package com.uvr.hqs_phone.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPreferencesTest {

    @Test
    fun collectableExperimentDate_returnsTrueForWeekdayWithinPeriod() {
        assertTrue(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-03",
                startDate = "2026-08-01",
                endDate = "2026-08-31"
            )
        )
    }

    @Test
    fun collectableExperimentDate_returnsFalseForSaturdayWithinPeriod() {
        assertFalse(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-08",
                startDate = "2026-08-01",
                endDate = "2026-08-31"
            )
        )
    }

    @Test
    fun collectableExperimentDate_returnsFalseForSundayWithinPeriod() {
        assertFalse(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-09",
                startDate = "2026-08-01",
                endDate = "2026-08-31"
            )
        )
    }

    @Test
    fun collectableExperimentDate_returnsFalseForWeekdayOutsidePeriod() {
        assertFalse(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-09-01",
                startDate = "2026-08-01",
                endDate = "2026-08-31"
            )
        )
    }

    @Test
    fun collectableExperimentDate_fridayWeekendMondaySimulation() {
        val startDate = "2026-08-01"
        val endDate = "2026-08-31"

        assertTrue(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-07",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertFalse(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-08",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertFalse(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-09",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertTrue(
            UserPreferences.isDateCollectableInExperimentPeriod(
                date = "2026-08-10",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertEquals(
            "2026-08-10",
            UserPreferences.nextCollectableDateInExperimentPeriod(
                fromDate = "2026-08-08",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertEquals(
            "2026-08-10",
            UserPreferences.nextCollectableDateInExperimentPeriod(
                fromDate = "2026-08-09",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertEquals(
            "2026-08-07",
            UserPreferences.previousCollectableDateInExperimentPeriod(
                beforeDate = "2026-08-08",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertEquals(
            "2026-08-07",
            UserPreferences.previousCollectableDateInExperimentPeriod(
                beforeDate = "2026-08-09",
                startDate = startDate,
                endDate = endDate
            )
        )
        assertEquals(
            "2026-08-07",
            UserPreferences.previousCollectableDateInExperimentPeriod(
                beforeDate = "2026-08-10",
                startDate = startDate,
                endDate = endDate
            )
        )
    }

    @Test
    fun nextCollectableDate_returnsNullWhenWeekendEndsExperiment() {
        assertEquals(
            null,
            UserPreferences.nextCollectableDateInExperimentPeriod(
                fromDate = "2026-08-08",
                startDate = "2026-08-01",
                endDate = "2026-08-09"
            )
        )
    }
}
