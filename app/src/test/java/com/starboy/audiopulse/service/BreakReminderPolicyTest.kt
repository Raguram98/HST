package com.starboy.audiopulse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakReminderPolicyTest {
    @Test fun startsImmediatelyForFirstWarningAndUsesLogicalSession() {
        val state = BreakReminderPolicy.startIfNeeded(BreakReminderState(), 77L, 1000L)
        assertEquals(77L, state.sessionId)
        assertEquals(1000L, state.firstReminderDueAtMs)
        assertTrue(BreakReminderPolicy.evaluate(state, 77L, 1000L, 5).shouldRemind)
    }

    @Test fun shortReconnectKeepsScheduleAndDifferentSessionStartsFresh() {
        val state = BreakReminderPolicy.startIfNeeded(BreakReminderState(), 77L, 1000L)
        assertEquals(state, BreakReminderPolicy.startIfNeeded(state, 77L, 9000L))
        assertEquals(88L, BreakReminderPolicy.startIfNeeded(state, 88L, 9000L).sessionId)
    }

    @Test fun missedIntervalsProduceOnlyOneCatchUpReminder() {
        val state = BreakReminderPolicy.startIfNeeded(BreakReminderState(), 77L, 1000L)
        val first = BreakReminderPolicy.evaluate(state, 77L, 1000L, 5)
        val late = BreakReminderPolicy.evaluate(first.state, 77L, 60 * 60_000L, 5)
        assertTrue(late.shouldRemind)
        assertFalse(BreakReminderPolicy.evaluate(late.state, 77L, 60 * 60_000L, 5).shouldRemind)
    }

    @Test fun wrongSessionCannotConsumeReminder() {
        val state = BreakReminderPolicy.startIfNeeded(BreakReminderState(), 77L, 1000L)
        assertFalse(BreakReminderPolicy.evaluate(state, 88L, 1000L, 5).shouldRemind)
    }
}