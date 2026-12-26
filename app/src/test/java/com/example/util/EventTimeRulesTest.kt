package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventTimeRulesTest {
    @Test
    fun endPastMidnight_isCutToEndOfDay() {
        assertEquals("23:59", EventTimeRules.endWithinDay("23:30", "00:30"))
        assertEquals("23:59", EventTimeRules.endWithinDay("23:00", "00:00"))
    }

    @Test
    fun otherTimes_areKept() {
        assertEquals("10:00", EventTimeRules.endWithinDay("09:00", "10:00"))
        assertEquals("23:59", EventTimeRules.endWithinDay("23:59", "23:59"))
        assertEquals("08:00", EventTimeRules.endWithinDay(null, "08:00"))
        assertNull(EventTimeRules.endWithinDay("09:00", null))
    }
}
