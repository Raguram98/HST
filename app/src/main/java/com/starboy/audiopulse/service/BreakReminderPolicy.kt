package com.starboy.audiopulse.service

import android.content.Context

data class BreakReminderState(
    val sessionId: Long = 0L,
    val firstReminderDueAtMs: Long = 0L,
    val nextReminderDueAtMs: Long = 0L
)

data class BreakReminderDecision(
    val state: BreakReminderState,
    val shouldRemind: Boolean
)

/** Pure scheduling rules: one reminder per due check, with no catch-up burst. */
object BreakReminderPolicy {
    fun startIfNeeded(state: BreakReminderState, sessionId: Long, now: Long): BreakReminderState {
        if (sessionId <= 0L || state.sessionId == sessionId) return state
        return BreakReminderState(
            sessionId = sessionId,
            firstReminderDueAtMs = now,
            nextReminderDueAtMs = now
        )
    }

    fun evaluate(
        state: BreakReminderState,
        sessionId: Long,
        now: Long,
        intervalMinutes: Int
    ): BreakReminderDecision {
        if (sessionId <= 0L || state.sessionId != sessionId ||
            state.nextReminderDueAtMs <= 0L || now < state.nextReminderDueAtMs
        ) return BreakReminderDecision(state, false)

        val intervalMs = intervalMinutes.coerceIn(5, 60) * 60_000L
        return BreakReminderDecision(
            state = state.copy(nextReminderDueAtMs = now + intervalMs),
            shouldRemind = true
        )
    }
}

object BreakReminderSessionStore {
    private const val PREFERENCES_NAME = "ear_safety_break_reminders"
    private const val KEY_SESSION_ID = "reminder_session_id"
    private const val KEY_FIRST_DUE = "first_reminder_due"
    private const val KEY_NEXT_DUE = "next_reminder_due_at_ms"

    @Synchronized
    fun startIfNeeded(context: Context, sessionId: Long, now: Long) {
        val prefs = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val state = read(prefs)
        val updated = BreakReminderPolicy.startIfNeeded(state, sessionId, now)
        if (updated != state) save(prefs, updated)
    }

    @Synchronized
    fun poll(context: Context, sessionId: Long, now: Long, intervalMinutes: Int): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val decision = BreakReminderPolicy.evaluate(read(prefs), sessionId, now, intervalMinutes)
        if (decision.state != read(prefs)) save(prefs, decision.state)
        return decision.shouldRemind
    }

    @Synchronized
    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun read(prefs: android.content.SharedPreferences) = BreakReminderState(
        sessionId = prefs.getLong(KEY_SESSION_ID, 0L),
        firstReminderDueAtMs = prefs.getLong(KEY_FIRST_DUE, 0L),
        nextReminderDueAtMs = prefs.getLong(KEY_NEXT_DUE, 0L)
    )

    private fun save(prefs: android.content.SharedPreferences, state: BreakReminderState) {
        prefs.edit()
            .putLong(KEY_SESSION_ID, state.sessionId)
            .putLong(KEY_FIRST_DUE, state.firstReminderDueAtMs)
            .putLong(KEY_NEXT_DUE, state.nextReminderDueAtMs)
            .commit()
    }
}