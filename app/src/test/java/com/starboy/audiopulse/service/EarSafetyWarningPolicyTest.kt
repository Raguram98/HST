package com.starboy.audiopulse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EarSafetyWarningPolicyTest {
    @Test
    fun thresholdReached_emitsFirstWarningForSession() {
        assertTrue(
            EarSafetyWarningPolicy.shouldEmitFirstWarning(
                accumulatedListeningMs = 60_000L,
                thresholdMs = 60_000L,
                sessionId = 41L,
                warnedSessionId = 0L
            )
        )
    }

    @Test
    fun shortReconnect_keepsLogicalSessionIdAndDoesNotEmitAgain() {
        val disconnected = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            inactiveSince = 110_000L,
            wasActive = false
        )
        val reconnected = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 130_000L,
            wasActive = true
        )
        val logicalSessionId = EarSafetyWarningPolicy.resolveSessionId(
            storedSessionId = 41L,
            activeDatabaseSessionId = 58L,
            currentState = disconnected,
            updatedState = reconnected,
            now = 130_000L,
            breakGapMs = 60_000L
        )

        assertEquals(41L, logicalSessionId)
        assertFalse(
            EarSafetyWarningPolicy.shouldEmitFirstWarning(
                accumulatedListeningMs = 75_000L,
                thresholdMs = 60_000L,
                sessionId = logicalSessionId,
                warnedSessionId = 41L
            )
        )
    }

    @Test
    fun completedBreak_startsNewLogicalSession() {
        val disconnected = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            inactiveSince = 110_000L,
            wasActive = false
        )
        val reconnected = EarSafetyTimerState(
            accumulatedListeningMs = 0L,
            lastActiveAt = 170_000L,
            wasActive = true
        )
        val logicalSessionId = EarSafetyWarningPolicy.resolveSessionId(
            storedSessionId = 41L,
            activeDatabaseSessionId = 58L,
            currentState = disconnected,
            updatedState = reconnected,
            now = 170_000L,
            breakGapMs = 60_000L
        )

        assertEquals(58L, logicalSessionId)
        assertTrue(
            EarSafetyWarningPolicy.shouldEmitFirstWarning(
                accumulatedListeningMs = 60_000L,
                thresholdMs = 60_000L,
                sessionId = logicalSessionId,
                warnedSessionId = 41L
            )
        )
    }

    @Test
    fun thresholdNotReached_doesNotEmitWarning() {
        assertFalse(
            EarSafetyWarningPolicy.shouldEmitFirstWarning(
                accumulatedListeningMs = 59_999L,
                thresholdMs = 60_000L,
                sessionId = 41L,
                warnedSessionId = 0L
            )
        )
    }
}
