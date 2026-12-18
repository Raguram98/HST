package com.starboy.audiopulse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EarSafetyTimerPolicyTest {
    private val breakGapMs = 60_000L

    @Test
    fun activeSamples_accumulateListeningTime() {
        val first = EarSafetyTimerPolicy.update(
            state = EarSafetyTimerState(),
            hasActiveHeadphoneSession = true,
            now = 10_000L,
            breakGapMs = breakGapMs
        )
        val second = EarSafetyTimerPolicy.update(
            state = first,
            hasActiveHeadphoneSession = true,
            now = 12_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(0L, first.accumulatedListeningMs)
        assertEquals(2_000L, second.accumulatedListeningMs)
        assertTrue(second.wasActive)
    }

    @Test
    fun shortInactiveGapReconnect_keepsResumeMarkerAndAccumulatedTime() {
        val active = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            wasActive = true
        )
        val disconnected = EarSafetyTimerPolicy.update(
            state = active,
            hasActiveHeadphoneSession = false,
            now = 110_000L,
            breakGapMs = breakGapMs
        )
        val reconnected = EarSafetyTimerPolicy.update(
            state = disconnected,
            hasActiveHeadphoneSession = true,
            now = 130_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(30_000L, disconnected.accumulatedListeningMs)
        // A non-zero inactive marker is what the decision logger labels RESUMED.
        assertTrue(disconnected.inactiveSince > 0L)
        assertEquals(110_000L, disconnected.inactiveSince)
        assertFalse(disconnected.wasActive)
        assertEquals(30_000L, reconnected.accumulatedListeningMs)
        assertEquals(130_000L, reconnected.lastActiveAt)
        assertEquals(0L, reconnected.inactiveSince)
        assertTrue(reconnected.wasActive)
    }

    @Test
    fun resetThenIdleThenReconnect_keepsStartMarkerClearAndAccumulationZero() {
        val reset = EarSafetyTimerState()

        val afterIdleTick = EarSafetyTimerPolicy.update(
            state = reset,
            hasActiveHeadphoneSession = false,
            now = 180_000L,
            breakGapMs = breakGapMs
        )
        val reconnected = EarSafetyTimerPolicy.update(
            state = afterIdleTick,
            hasActiveHeadphoneSession = true,
            now = 181_000L,
            breakGapMs = breakGapMs
        )

        // The decision logger uses an empty inactiveSince marker to label this STARTED.
        assertEquals(0L, afterIdleTick.inactiveSince)
        assertEquals(0L, reconnected.accumulatedListeningMs)
        assertEquals(181_000L, reconnected.lastActiveAt)
        assertEquals(0L, reconnected.inactiveSince)
        assertTrue(reconnected.wasActive)
    }

    @Test
    fun resetThenNewDisconnect_measuresBreakFromNewDisconnect() {
        val reset = EarSafetyTimerState()
        val idleAfterReset = EarSafetyTimerPolicy.update(
            state = reset,
            hasActiveHeadphoneSession = false,
            now = 180_000L,
            breakGapMs = breakGapMs
        )
        val connected = EarSafetyTimerPolicy.update(
            state = idleAfterReset,
            hasActiveHeadphoneSession = true,
            now = 200_000L,
            breakGapMs = breakGapMs
        )
        val newlyDisconnected = EarSafetyTimerPolicy.update(
            state = connected,
            hasActiveHeadphoneSession = false,
            now = 210_000L,
            breakGapMs = breakGapMs
        )
        val beforeNewBreakCompletes = EarSafetyTimerPolicy.update(
            state = newlyDisconnected,
            hasActiveHeadphoneSession = false,
            now = 269_999L,
            breakGapMs = breakGapMs
        )
        val afterNewBreakCompletes = EarSafetyTimerPolicy.update(
            state = beforeNewBreakCompletes,
            hasActiveHeadphoneSession = false,
            now = 270_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(0L, idleAfterReset.inactiveSince)
        assertEquals(200_000L, connected.lastActiveAt)
        assertEquals(210_000L, newlyDisconnected.inactiveSince)
        assertEquals(0L, beforeNewBreakCompletes.accumulatedListeningMs)
        assertEquals(210_000L, beforeNewBreakCompletes.inactiveSince)
        assertEquals(EarSafetyTimerState(), afterNewBreakCompletes)
    }

    @Test
    fun inactiveGapMustReachFullConfiguredDurationBeforeReset() {
        val active = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            wasActive = true
        )
        val disconnected = EarSafetyTimerPolicy.update(
            state = active,
            hasActiveHeadphoneSession = false,
            now = 110_000L,
            breakGapMs = breakGapMs
        )
        val beforeBreakCompletes = EarSafetyTimerPolicy.update(
            state = disconnected,
            hasActiveHeadphoneSession = false,
            now = 169_999L,
            breakGapMs = breakGapMs
        )
        val reset = EarSafetyTimerPolicy.update(
            state = beforeBreakCompletes,
            hasActiveHeadphoneSession = false,
            now = 170_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(30_000L, beforeBreakCompletes.accumulatedListeningMs)
        assertEquals(EarSafetyTimerState(), reset)
    }

    @Test
    fun reconnectAfterConfiguredBreakGap_startsNewListeningPeriod() {
        val paused = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            inactiveSince = 100_000L,
            wasActive = false
        )

        val reconnected = EarSafetyTimerPolicy.update(
            state = paused,
            hasActiveHeadphoneSession = true,
            now = 160_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(0L, reconnected.accumulatedListeningMs)
        assertEquals(160_000L, reconnected.lastActiveAt)
        assertTrue(reconnected.wasActive)
    }

    @Test
    fun serviceUnavailableForFullBreakGap_deviceAbsent_resetsTimer() {
        val activeBeforeServiceStopped = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            wasActive = true
        )

        val afterServiceRestarts = EarSafetyTimerPolicy.update(
            state = activeBeforeServiceStopped,
            hasActiveHeadphoneSession = false,
            now = 160_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(EarSafetyTimerState(), afterServiceRestarts)
    }

    @Test
    fun missedSamplingWindowBelowBreakGap_isPausedNotCounted() {
        val active = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            wasActive = true
        )

        val resumed = EarSafetyTimerPolicy.update(
            state = active,
            hasActiveHeadphoneSession = true,
            now = 120_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(30_000L, resumed.accumulatedListeningMs)
        assertEquals(120_000L, resumed.lastActiveAt)
        assertTrue(resumed.wasActive)
    }

    @Test
    fun missedSamplingWindowAtBreakGap_preservesAccumulatedTimeWhileSessionActive() {
        val active = EarSafetyTimerState(
            accumulatedListeningMs = 30_000L,
            lastActiveAt = 100_000L,
            wasActive = true
        )

        val resumed = EarSafetyTimerPolicy.update(
            state = active,
            hasActiveHeadphoneSession = true,
            now = 160_000L,
            breakGapMs = breakGapMs
        )

        assertEquals(30_000L, resumed.accumulatedListeningMs)
        assertEquals(160_000L, resumed.lastActiveAt)
        assertTrue(resumed.wasActive)
    }
}
