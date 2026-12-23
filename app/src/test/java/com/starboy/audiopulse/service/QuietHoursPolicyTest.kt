package com.starboy.audiopulse.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietHoursPolicyTest {
    @Test fun overnightWindowIncludesBothSidesOfMidnight() {
        assertTrue(QuietHoursPolicy.isQuietAtMinute(22 * 60, 22 * 60, 7 * 60, true))
        assertTrue(QuietHoursPolicy.isQuietAtMinute(2 * 60, 22 * 60, 7 * 60, true))
        assertFalse(QuietHoursPolicy.isQuietAtMinute(7 * 60, 22 * 60, 7 * 60, true))
        assertFalse(QuietHoursPolicy.isQuietAtMinute(12 * 60, 22 * 60, 7 * 60, true))
    }

    @Test fun daytimeWindowUsesHalfOpenBoundaries() {
        assertTrue(QuietHoursPolicy.isQuietAtMinute(13 * 60, 13 * 60, 15 * 60, true))
        assertFalse(QuietHoursPolicy.isQuietAtMinute(15 * 60, 13 * 60, 15 * 60, true))
    }

    @Test fun disabledAndEqualEndpointsAreNotQuiet() {
        assertFalse(QuietHoursPolicy.isQuietAtMinute(23 * 60, 22 * 60, 7 * 60, false))
        assertFalse(QuietHoursPolicy.isQuietAtMinute(12 * 60, 600, 600, true))
    }
}