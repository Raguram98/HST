package com.starboy.audiopulse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRecoveryPolicyTest {
    @Test
    fun deviceAbsent_closesAtLastSeenTimestamp() {
        val decision = SessionRecoveryPolicy.decide(
            hasOpenSession = true,
            deviceConnected = false,
            lastSeenAt = 120_000L,
            sessionStart = 10_000L,
            now = 200_000L
        )

        assertEquals(SessionRecoveryAction.CLOSE_ABSENT, decision.action)
        assertEquals(120_000L, decision.closeAt)
        assertEquals("closed_at_last_seen_device_absent", decision.reason)
        assertFalse(decision.createReplacement)
    }

    @Test
    fun devicePresentAfterGap_closesOldSessionAndStartsReplacement() {
        val decision = SessionRecoveryPolicy.decide(
            hasOpenSession = true,
            deviceConnected = true,
            lastSeenAt = 100_000L,
            sessionStart = 10_000L,
            now = 145_001L
        )

        assertEquals(SessionRecoveryAction.CLOSE_GAP, decision.action)
        assertEquals(100_000L, decision.closeAt)
        assertEquals("closed_at_last_seen_gap", decision.reason)
        assertTrue(decision.createReplacement)
    }

    @Test
    fun devicePresentWithRecentLastSeen_keepsSessionOpen() {
        val decision = SessionRecoveryPolicy.decide(
            hasOpenSession = true,
            deviceConnected = true,
            lastSeenAt = 100_000L,
            sessionStart = 10_000L,
            now = 145_000L
        )

        assertEquals(SessionRecoveryAction.KEEP_OPEN, decision.action)
        assertNull(decision.closeAt)
        assertEquals("device_still_connected", decision.reason)
        assertFalse(decision.createReplacement)
    }

    @Test
    fun noOpenSession_returnsNoOpenSessionDecision() {
        val decision = SessionRecoveryPolicy.decide(
            hasOpenSession = false,
            deviceConnected = true,
            lastSeenAt = null,
            sessionStart = 10_000L,
            now = 200_000L
        )

        assertEquals(SessionRecoveryAction.NO_OPEN_SESSION, decision.action)
        assertEquals("no_open_session", decision.reason)
        assertNull(decision.closeAt)
        assertFalse(decision.createReplacement)
    }

    @Test
    fun missingLastSeen_legacySessionClosesAtSessionStart() {
        val sessionStart = 10_000L
        val decision = SessionRecoveryPolicy.decide(
            hasOpenSession = true,
            deviceConnected = true,
            lastSeenAt = null,
            sessionStart = sessionStart,
            now = 200_000L
        )

        assertEquals(SessionRecoveryAction.CLOSE_LEGACY, decision.action)
        assertEquals(sessionStart, decision.closeAt)
        assertEquals("closed_at_session_start_legacy_last_seen_missing", decision.reason)
        assertTrue(decision.createReplacement)
    }
}
