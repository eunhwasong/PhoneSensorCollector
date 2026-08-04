package com.uvr.hqs_phone

import org.junit.Assert.assertEquals
import org.junit.Test

class OnboardingActivityTest {

    @Test
    fun defaultEndDateFor_movesSundayEndDateBackToFriday() {
        assertEquals("2026-08-21", defaultEndDateFor("2026-08-03"))
    }

    @Test
    fun defaultEndDateFor_keepsWeekdayEndDate() {
        assertEquals("2026-08-24", defaultEndDateFor("2026-08-04"))
    }
}
