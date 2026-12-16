package com.starboy.audiopulse.service

import android.content.Context

/**
 * Stores ear-safety timer state separately from Room so no database migration
 * is needed for the listening timer.
 */
object EarSafetyStateStore {
    private const val PREFERENCES_NAME = "audiopulse_ear_safety_state"
    private const val KEY_ACCUMULATED_LISTENING_MS = "accumulated_listening_ms"
    private const val KEY_LAST_ACTIVE_AT = "last_active_at"
    private const val KEY_INACTIVE_SINCE = "inactive_since"
    private const val KEY_WAS_ACTIVE = "was_active"

    fun read(context: Context): EarSafetyTimerState {
        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        return EarSafetyTimerState(
            accumulatedListeningMs = preferences.getLong(KEY_ACCUMULATED_LISTENING_MS, 0L),
            lastActiveAt = preferences.getLong(KEY_LAST_ACTIVE_AT, 0L),
            inactiveSince = preferences.getLong(KEY_INACTIVE_SINCE, 0L),
            wasActive = preferences.getBoolean(KEY_WAS_ACTIVE, false)
        )
    }

    fun save(context: Context, state: EarSafetyTimerState) {
        context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        ).edit()
            .putLong(KEY_ACCUMULATED_LISTENING_MS, state.accumulatedListeningMs.coerceAtLeast(0L))
            .putLong(KEY_LAST_ACTIVE_AT, state.lastActiveAt.coerceAtLeast(0L))
            .putLong(KEY_INACTIVE_SINCE, state.inactiveSince.coerceAtLeast(0L))
            .putBoolean(KEY_WAS_ACTIVE, state.wasActive)
            .commit()
    }
}
