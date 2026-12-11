package com.starboy.audiopulse.service

import android.content.Context

/**
 * Persists the last time each open session's device was confirmed connected.
 * Kept outside Room so the session schema remains unchanged.
 */
object SessionLastSeenStore {
    private const val PREFS_NAME = "audiopulse_session_last_seen"
    private const val KEY_PREFIX = "session_"

    fun update(context: Context, sessionId: Long, timestamp: Long = System.currentTimeMillis()) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(keyFor(sessionId), timestamp)
            .apply()
    }

    fun get(context: Context, sessionId: Long): Long? {
        val preferences = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = keyFor(sessionId)
        return if (preferences.contains(key)) preferences.getLong(key, 0L) else null
    }

    fun clear(context: Context, sessionId: Long) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(keyFor(sessionId))
            .apply()
    }

    private fun keyFor(sessionId: Long): String = "$KEY_PREFIX$sessionId"
}
