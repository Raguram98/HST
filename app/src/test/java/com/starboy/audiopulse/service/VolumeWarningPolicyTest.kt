package com.starboy.audiopulse.service

import com.starboy.audiopulse.data.EarSafetyPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeWarningPolicyTest {
    @Test
    fun oncePerSession_emitsOnlyOneWarningForLogicalListeningPeriod() {
        val first = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        )
        val second = VolumeWarningPolicy.evaluate(
            first.state, 41L, 90, 80, true,
            EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        )

        assertTrue(first.shouldWarn)
        assertFalse(second.shouldWarn)
    }

    @Test
    fun oncePerSession_shortReconnectDoesNotRearm() {
        val first = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        )
        val reconnected = VolumeWarningPolicy.evaluate(
            first.state, 41L, 88, 80, true,
            EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        )

        assertTrue(first.shouldWarn)
        assertFalse(reconnected.shouldWarn)
    }

    @Test
    fun oncePerSession_newLogicalPeriodAllowsAnotherWarning() {
        val first = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        )
        val nextPeriod = VolumeWarningPolicy.evaluate(
            first.state, 58L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_ONCE_PER_SESSION
        )

        assertTrue(first.shouldWarn)
        assertTrue(nextPeriod.shouldWarn)
    }

    @Test
    fun everyTime_emitsOnlyOnUpwardCrossing() {
        val first = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )
        val remainsHigh = VolumeWarningPolicy.evaluate(
            first.state, 41L, 90, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )

        assertTrue(first.shouldWarn)
        assertFalse(remainsHigh.shouldWarn)
    }

    @Test
    fun everyTime_persistsAboveStateAcrossPolicyRestart() {
        val beforeRestart = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )
        // The returned state is the exact snapshot written by the store and
        // loaded by a new policy instance after process restart.
        val afterRestart = VolumeWarningPolicy.evaluate(
            beforeRestart.state, 41L, 87, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )

        assertTrue(beforeRestart.shouldWarn)
        assertFalse(afterRestart.shouldWarn)
    }

    @Test
    fun everyTime_fallingBelowThresholdRearmsWarning() {
        val first = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )
        val below = VolumeWarningPolicy.evaluate(
            first.state, 41L, 75, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )
        val risesAgain = VolumeWarningPolicy.evaluate(
            below.state, 41L, 85, 80, true,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )

        assertFalse(below.shouldWarn)
        assertTrue(risesAgain.shouldWarn)
    }

    @Test
    fun off_doesNotEmitWarning() {
        val decision = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 90, 80, true,
            EarSafetyPreferences.FREQUENCY_OFF
        )

        assertFalse(decision.shouldWarn)
    }

    @Test
    fun disabledMasterSwitch_doesNotEmitWarning() {
        val decision = VolumeWarningPolicy.evaluate(
            VolumeWarningState(), 41L, 90, 80, false,
            EarSafetyPreferences.FREQUENCY_EVERY_TIME
        )

        assertFalse(decision.shouldWarn)
    }
}
